package ru.cyberbiology.test.stats;

import java.util.Arrays;

import ru.cyberbiology.test.Bot;
import ru.cyberbiology.test.Cells;
import ru.cyberbiology.test.World;

/**
 * Сбор статистики мира в кольцевой буфер (по умолчанию {@link #DEFAULT_CAPACITY} точек).
 *
 * Снимать точки нужно на потоке мира между поколениями (там, где мир не меняется): из
 * {@code MainWindow.paint()}. Горячий цикл поколений не затрагивается: проход по матрице делается
 * раз за кадр, а не за поколение, и на ходу не чаще раза в {@link #MIN_INTERVAL_NANOS}.
 * Читать ({@link #snapshot()}) можно из любого потока.
 */
public class StatsCollector
{
	public static final int DEFAULT_CAPACITY = 2000;
	/** На ходу точки снимаются не чаще этого интервала (нс); на паузе - при каждой перерисовке. */
	static final long MIN_INTERVAL_NANOS = 200_000_000L;

	private final StatsSample[] ring;
	private int start; // индекс самой старой точки
	private int size;
	private long lastSampleNanos;
	/** мир, для которого набрана история: при смене мира (новый мир, загрузка) история сбрасывается */
	private World lastWorld;

	// переиспользуемая таблица хешей геномов (только поток, снимающий точки)
	private long[] table = new long[1024];

	public StatsCollector()
	{
		this(DEFAULT_CAPACITY);
	}

	public StatsCollector(int capacity)
	{
		if (capacity < 1)
			throw new IllegalArgumentException("capacity = " + capacity);
		ring = new StatsSample[capacity];
	}

	public int capacity()
	{
		return ring.length;
	}

	/**
	 * Вызывается на каждый кадр на потоке мира. Снимает точку всегда, если мир на паузе,
	 * и не чаще {@link #MIN_INTERVAL_NANOS}, если мир считается.
	 */
	public void onFrame(World world, boolean paused)
	{
		onFrame(world, paused, System.nanoTime());
	}

	void onFrame(World world, boolean paused, long nowNanos)
	{
		if (!paused && world == lastWorld && size() > 0 && nowNanos - lastSampleNanos < MIN_INTERVAL_NANOS)
			return;
		lastSampleNanos = nowNanos;
		add(world, compute(world));
	}

	/** Снимает точку безусловно (для тестов и ручного вызова). */
	public void sample(World world)
	{
		lastSampleNanos = System.nanoTime();
		add(world, compute(world));
	}

	private synchronized void add(World world, StatsSample s)
	{
		boolean newWorld = world != lastWorld;
		lastWorld = world;
		if (size > 0)
		{
			StatsSample last = ring[(start + size - 1) % ring.length];
			if (newWorld || s.generation() < last.generation())
			{ // новый мир или откат поколений - прежняя история не относится к этому миру
				clearLocked();
			} else if (s.generation() == last.generation())
			{ // то же поколение (пауза, правка мира): обновляем последнюю точку
				ring[(start + size - 1) % ring.length] = s;
				return;
			}
		}
		if (size < ring.length)
		{
			ring[(start + size) % ring.length] = s;
			size++;
		} else
		{
			ring[start] = s; // вытесняем самую старую
			start = (start + 1) % ring.length;
		}
	}

	/** Копия накопленных точек от старых к новым. */
	public synchronized StatsSample[] snapshot()
	{
		StatsSample[] out = new StatsSample[size];
		for (int i = 0; i < size; i++)
			out[i] = ring[(start + i) % ring.length];
		return out;
	}

	public synchronized int size()
	{
		return size;
	}

	public synchronized void clear()
	{
		clearLocked();
		lastWorld = null;
	}

	private void clearLocked()
	{
		Arrays.fill(ring, null);
		start = 0;
		size = 0;
	}

	// ============================== вычисление ==============================

	/** Считает точку по текущему состоянию мира (один проход по матрице). */
	StatsSample compute(World world)
	{
		int population = 0;
		int organic = 0;
		long health = 0;
		long mineral = 0;
		int predators = 0;
		int plants = 0;
		int minerals = 0;
		int distinct = 0;
		int mask = table.length - 1;
		final Cells s = world.cells;
		final byte[] alive = s.alive;
		{
			for (int c = 0; c < s.size; c++)
			{
				int a = alive[c];
				if (a == 0)
					continue;
				if (a != Bot.LV_ALIVE)
				{
					organic++;
					continue;
				}
				population++;
				health += s.health[c];
				mineral += s.mineral[c];
				switch (dominantChannel(s.red[c], s.green[c], s.blue[c]))
				{
					case 0 -> predators++;
					case 1 -> plants++;
					default -> minerals++;
				}
				// число различных геномов: открытая адресация по хешу, 0 означает «пусто»
				if (distinct * 2 >= table.length)
				{ // таблица заполнена наполовину - увеличиваем и перекладываем
					rehash();
					mask = table.length - 1;
				}
				long h = GenomeHash.of(s.mind, c * Cells.MIND_SIZE, Cells.MIND_SIZE) | 1L; // младший бит всегда 1, значит h != 0
				int i = (int) (h >>> 1) & mask;
				while (table[i] != 0 && table[i] != h)
					i = (i + 1) & mask;
				if (table[i] == 0)
				{
					table[i] = h;
					distinct++;
				}
			}
		}
		Arrays.fill(table, 0L);
		double pop = population;
		return new StatsSample(world.generation, population, organic, population == 0 ? 0 : health / pop,
				population == 0 ? 0 : mineral / pop, distinct, population == 0 ? 0 : predators / pop,
				population == 0 ? 0 : plants / pop, population == 0 ? 0 : minerals / pop);
	}

	private void rehash()
	{
		long[] old = table;
		long[] bigger = new long[old.length * 2];
		int mask = bigger.length - 1;
		for (long h : old)
		{
			if (h == 0)
				continue;
			int i = (int) (h >>> 1) & mask;
			while (bigger[i] != 0)
				i = (i + 1) & mask;
			bigger[i] = h;
		}
		table = bigger;
	}

	/**
	 * Доминирующий канал цвета: 0 - красный (хищник), 1 - зеленый (фотосинтез), 2 - синий (минералы).
	 * При равенстве приоритет у зеленого (стартовый «Адам» 170/170/170 - фотосинтетик), затем у красного.
	 */
	static int dominantChannel(int red, int green, int blue)
	{
		if (green >= red && green >= blue)
			return 1;
		return red >= blue ? 0 : 2;
	}
}
