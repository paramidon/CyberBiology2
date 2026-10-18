package ru.cyberbiology.test.tools;

import java.util.Collection;

import ru.cyberbiology.test.Bot;
import ru.cyberbiology.test.Cells;
import ru.cyberbiology.test.World;
import ru.cyberbiology.test.tools.Brush.Cell;

/**
 * Правки мира, которые делают инструменты. Все методы работают с матрицей напрямую,
 * поэтому вызывать их нужно только в потоке мира: {@code world.enqueue(w -> WorldEdits.erase(w, cells))}
 * (или напрямую в тесте, пока поток мира не запущен). Клетки за пределами мира пропускаются.
 */
public final class WorldEdits
{
	/** Энергия бота, поставленного инструментом (у Адама 990 - сразу делился бы) */
	public static final int PLACED_BOT_HEALTH = 500;
	/** Цвет поставленного бота - серый, как у Адама */
	public static final int PLACED_BOT_COLOR = 170;

	private WorldEdits()
	{
	}

	public static boolean inside(World world, int x, int y)
	{
		return x >= 0 && y >= 0 && x < world.width && y < world.height;
	}

	/** Ластик: убирает бота или органику; многоклеточные связи чистит {@code Cells.deleteBot}. Возвращает число убранных. */
	public static int erase(World world, Collection<Cell> cells)
	{
		int count = 0;
		for (Cell c : cells)
			if (erase(world, c.x(), c.y()))
				count++;
		return count;
	}

	public static boolean erase(World world, int x, int y)
	{
		if (!inside(world, x, y))
			return false;
		Cells s = world.cells;
		int c = s.index(x, y);
		if (s.isEmpty(c))
			return false;
		s.deleteBot(c);
		return true;
	}

	/** Ставит органику (тонущую) на пустые клетки; занятые не трогает. Возвращает число поставленных. */
	public static int placeOrganic(World world, Collection<Cell> cells)
	{
		int count = 0;
		for (Cell c : cells)
			if (placeOrganic(world, c.x(), c.y()))
				count++;
		return count;
	}

	public static boolean placeOrganic(World world, int x, int y)
	{
		if (!inside(world, x, y) || !world.cells.isEmpty(world.cells.index(x, y)))
			return false;
		Cells s = world.cells;
		int c = s.spawn(x, y);
		s.alive[c] = Bot.LV_ORGANIC_SINK;
		s.health[c] = 0;
		world.organicBorn(c);
		return true;
	}

	/**
	 * Ставит ботов на пустые клетки, геном для каждой клетки берет у набора (по вызову на клетку).
	 * Занятые клетки не трогаются. Возвращает число поставленных ботов.
	 */
	public static int placeBots(World world, Collection<Cell> cells, GenomePreset preset)
	{
		int count = 0;
		for (Cell c : cells)
		{
			if (!inside(world, c.x(), c.y()) || !world.cells.isEmpty(world.cells.index(c.x(), c.y())))
				continue;
			byte[] genome = preset.create(world.getRandom());
			if (genome != null && placeBot(world, c.x(), c.y(), genome) != null)
				count++;
		}
		return count;
	}

	/**
	 * Ставит одного бота с данным геномом на пустую клетку. Возвращает бота или {@code null}, если клетка занята
	 * или вне мира. Команды приводятся к диапазону 0..63 (иначе мир упал бы на неизвестной команде).
	 * Направление случайное (генератор мира), энергия {@link #PLACED_BOT_HEALTH}, минералов нет.
	 */
	public static Bot placeBot(World world, int x, int y, byte[] genome)
	{
		if (!inside(world, x, y) || !world.cells.isEmpty(world.cells.index(x, y)))
			return null;
		if (genome == null || genome.length != Bot.MIND_SIZE)
			throw new IllegalArgumentException("Геном должен быть из " + Bot.MIND_SIZE + " байт");
		Cells s = world.cells;
		int direction = world.getRandom().nextInt(8);
		int c = s.spawn(x, y);
		s.adr[c] = 0;
		s.health[c] = PLACED_BOT_HEALTH;
		s.mineral[c] = 0;
		s.alive[c] = Bot.LV_ALIVE;
		s.red[c] = PLACED_BOT_COLOR;
		s.green[c] = PLACED_BOT_COLOR;
		s.blue[c] = PLACED_BOT_COLOR;
		s.direction[c] = (byte) direction;
		for (int i = 0; i < Bot.MIND_SIZE; i++)
			s.mind[c * Bot.MIND_SIZE + i] = (byte) Math.floorMod((int) genome[i], Bot.MIND_SIZE);
		return world.getBot(x, y);
	}

	/**
	 * Заменяет геном живого бота (редактор генома). Бот должен быть жив и стоять в своей клетке мира
	 * (его могли съесть или стереть, пока открыт редактор): иначе ничего не делает и возвращает {@code false}.
	 * Значения приводятся к 0..63, как при установке бота. Указатель команды (adr), энергия и прочее не меняются.
	 */
	public static boolean setGenome(World world, Bot bot, byte[] genome)
	{
		if (genome == null || genome.length != Bot.MIND_SIZE)
			throw new IllegalArgumentException("Геном должен быть из " + Bot.MIND_SIZE + " байт");
		if (bot == null || !bot.isAlive())
			return false;
		bot.setMind(GenomeText.normalized(genome));
		return true;
	}

	/** Копия генома живого бота в клетке или {@code null} (пусто, органика, вне мира) */
	public static byte[] readGenome(World world, int x, int y)
	{
		if (!inside(world, x, y))
			return null;
		Cells s = world.cells;
		int c = s.index(x, y);
		if (s.alive[c] != Bot.LV_ALIVE)
			return null;
		return s.genome(c);
	}
}
