package ru.cyberbiology.test;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import javax.swing.JPanel;

import ru.cyberbiology.test.stats.StatsCollector;
import ru.cyberbiology.test.view.ViewBasic;

/**
 * Бенчмарк мира. Сравнивать можно ТОЛЬКО запуски с одного и того же файла (dump):
 * свободно растущие миры отличаются по скорости в разы в зависимости от экосистемы.
 *
 * Запуск (из корня проекта; в Linux/macOS вместо gradlew.bat - ./gradlew):
 * <pre>
 *   gradlew.bat bench --args="dump [seed=1] [gens=14000] [file=build/bench/world.dump]"
 *   gradlew.bat bench --args="run  [file=build/bench/world.dump] [gens=2000] [warmup=1000] [repeats=5] [params]"
 * </pre>
 * {@code dump}: мир 480x250, зерно seed, Адам, gens поколений без окна, затем сохранение в файл.
 * Умолчание 14000 поколений при seed=1 дает "полный мир" (~14 тыс. живых, ~93 тыс. органики, ~13 тыс. пусто).
 * {@code run}: загружает файл и замеряет gens поколений; каждые 10 поколений рисует мир через ViewBasic
 * (на невидимой панели 1922x1002). Перед замером - прогрев JIT на отдельной копии (warmup поколений),
 * замер повторяется repeats раз, каждый раз с чистой копии из файла и с одним и тем же зерном 1,
 * поэтому хеш мира в конце должен совпадать от запуска к запуску, а при чистой оптимизации - и
 * между версиями кода.
 * Печатается: поколений/с, мс на поколение, из них отрисовка, число объектов (живые, органика, пусто).
 * {@code params} (6-й аргумент {@code run}): правила через запятую, ключи как в WorldParams, например
 * {@code organicHold=0} (сравнить скорость без T8) или {@code organicLifetime=500,scanAlternate=1}.
 * {@code compare}: то же, но две пары правил по очереди в одной JVM (умолчание: organicHold=1 против organicHold=0).
 * Шум между повторами на загруженной машине до +-20%: для сравнения берите ЛУЧШИЙ результат (и больше repeats).
 *
 * Формат файла: gzip, DataOutputStream: magic, width, height, число ботов, затем у каждого бота поля
 * как в снимке мира (adr, x, y, health, mineral, alive, c_red, c_green, c_blue, direction,
 * координаты prev/next многоклеточного, 64 байта генома).
 */
public class Bench
{
	static final int WIDTH = 480;
	static final int HEIGHT = 250;
	static final int DEFAULT_DUMP_GENS = 14000;
	static final String DEFAULT_FILE = "build/bench/world.dump";
	static final long RUN_SEED = 1;
	/** Параметры правил для {@code run} (null - умолчания); задаются 6-м аргументом */
	static WorldParams runParams;
	static final int RENDER_EVERY = 10;
	private static final int MAGIC = 0xCB0DA7A1;

	public static void main(String[] args) throws Exception
	{
		System.setProperty("java.awt.headless", "true");
		// размер ячейки (влияет только на стоимость отрисовки) берется из той же настройки, что и в окне; -DcellSize=N переопределяет
		World.setCellSize(Integer.getInteger("cellSize", new ru.cyberbiology.test.util.ProjectProperties("properties.xml").getCellSize()));
		if (args.length == 0)
		{
			usage();
			return;
		}
		switch (args[0])
		{
			case "dump" -> dump(parseLong(args, 1, 1), (int) parseLong(args, 2, DEFAULT_DUMP_GENS),
					arg(args, 3, DEFAULT_FILE));
			case "run" -> run(arg(args, 1, DEFAULT_FILE), (int) parseLong(args, 2, 2000),
					(int) parseLong(args, 3, 1000), (int) parseLong(args, 4, 5), arg(args, 5, ""));
			case "compare" -> compare(arg(args, 1, DEFAULT_FILE), (int) parseLong(args, 2, 2000),
					(int) parseLong(args, 3, 1000), (int) parseLong(args, 4, 7), arg(args, 5, "organicHold=1"),
					arg(args, 6, "organicHold=0"));
			default -> usage();
		}
	}

	private static void usage()
	{
		System.out.println(
				"Использование: bench --args=\"dump [seed] [gens] [file]\" | \"run [file] [gens] [warmup] [repeats] [params]\" | \"compare [file] [gens] [warmup] [repeats] [paramsA] [paramsB]\"");
		System.out.println("Подробности - в javadoc класса Bench.");
	}

	private static String arg(String[] args, int i, String def)
	{
		return args.length > i ? args[i] : def;
	}

	private static long parseLong(String[] args, int i, long def)
	{
		return args.length > i ? Long.parseLong(args[i]) : def;
	}

	// ============================== dump ==============================

	static void dump(long seed, int gens, String file) throws IOException
	{
		World world = new World(null, WIDTH, HEIGHT, seed);
		world.generateAdam();
		long t0 = System.nanoTime();
		for (int done = 0; done < gens;)
		{
			int n = Math.min(1000, gens - done);
			world.runHeadless(n);
			done += n;
			System.out.printf("  поколение %d: %s%n", world.generation, Counts.of(world));
		}
		double sec = (System.nanoTime() - t0) / 1e9;
		write(world, Path.of(file));
		System.out.printf("dump: seed=%d, %dx%d, %d поколений за %.1f с (%.0f пок/с) -> %s%n", seed, WIDTH, HEIGHT,
				gens, sec, gens / sec, file);
		System.out.println("  " + Counts.of(world) + String.format(", хеш=0x%016x", WorldHash.of(world)));
	}

	static void write(World world, Path file) throws IOException
	{
		if (file.getParent() != null)
			Files.createDirectories(file.getParent());
		Cells s = world.cells;
		int count = 0;
		for (int c = 0; c < s.size; c++)
			if (!s.isEmpty(c))
				count++;
		try (DataOutputStream out = new DataOutputStream(
				new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(file)), 1 << 16)))
		{
			out.writeInt(MAGIC);
			out.writeInt(world.width);
			out.writeInt(world.height);
			out.writeInt(count);
			for (int y = 0; y < world.height; y++)
			{
				for (int x = 0; x < world.width; x++)
				{
					int c = s.index(x, y);
					if (s.isEmpty(c))
						continue;
					BotData b = BotData.of(s, c);
					out.writeInt(b.adr);
					out.writeInt(b.x);
					out.writeInt(b.y);
					out.writeInt(b.health);
					out.writeInt(b.mineral);
					out.writeInt(b.alive);
					out.writeInt(b.c_red);
					out.writeInt(b.c_green);
					out.writeInt(b.c_blue);
					out.writeInt(b.direction);
					out.writeInt(b.mprevX);
					out.writeInt(b.mprevY);
					out.writeInt(b.mnextX);
					out.writeInt(b.mnextY);
					out.write(b.mind);
				}
			}
		}
	}

	/** Загружает мир из файла дампа; генератор случайных чисел получает зерно seed. */
	static World load(Path file, long seed) throws IOException
	{
		try (DataInputStream in = new DataInputStream(
				new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file)), 1 << 16)))
		{
			if (in.readInt() != MAGIC)
				throw new IOException("Не файл дампа бенчмарка: " + file);
			int width = in.readInt();
			int height = in.readInt();
			int count = in.readInt();
			World world = new World(null, width, height, seed);
			java.util.List<BotData> bots = new java.util.ArrayList<>(count);
			for (int i = 0; i < count; i++)
			{
				BotData b = new BotData();
				b.adr = in.readInt();
				b.x = in.readInt();
				b.y = in.readInt();
				b.health = in.readInt();
				b.mineral = in.readInt();
				b.alive = in.readInt();
				b.c_red = in.readInt();
				b.c_green = in.readInt();
				b.c_blue = in.readInt();
				b.direction = in.readInt();
				b.mprevX = in.readInt();
				b.mprevY = in.readInt();
				b.mnextX = in.readInt();
				b.mnextY = in.readInt();
				in.readFully(b.mind);
				bots.add(b);
			}
			world.setBots(bots);
			world.wakeAllOrganic(); // дамп мог быть записан с лежащей органикой (LV_ORGANIC_HOLD)
			if (runParams != null)
				world.setParams(runParams);
			return world;
		}
	}

	// ============================== run ==============================

	static void run(String file, int gens, int warmup, int repeats, String paramList) throws IOException
	{
		runParams = parseParams(paramList);
		Path path = Path.of(file);
		if (!Files.exists(path))
		{
			System.out.println("Нет файла " + file + ": сначала выполните dump");
			return;
		}
		World first = load(path, RUN_SEED);
		System.out.printf("run: %s, %dx%d, замер %d поколений x %d, прогрев %d, отрисовка каждые %d%n", file,
				first.width, first.height, gens, repeats, warmup, RENDER_EVERY);
		System.out.println("  начало: " + Counts.of(first));

		ViewBasic view = new ViewBasic();
		JPanel canvas = new JPanel();
		canvas.setSize(first.width * World.cellSize() + 2, first.height * World.cellSize() + 2);

		if (warmup > 0)
			timed(load(path, RUN_SEED), warmup, view, canvas); // прогрев JIT, результат не учитывается

		double[] rates = new double[repeats];
		long hash = 0;
		for (int r = 0; r < repeats; r++)
		{
			World world = load(path, RUN_SEED);
			Result res = timed(world, gens, view, canvas);
			rates[r] = res.gens / res.totalSec();
			hash = WorldHash.of(world);
			System.out.printf("  #%d: %.1f пок/с (%.3f мс/пок, из них отрисовка %.3f мс/пок, кадров %d), конец: %s%n",
					r + 1, rates[r], 1000 * res.totalSec() / res.gens, 1000 * res.renderNs / 1e9 / res.gens,
					res.frames, Counts.of(world));
		}
		double[] sorted = rates.clone();
		Arrays.sort(sorted);
		System.out.printf("ИТОГ: медиана %.1f пок/с, лучший %.1f пок/с, хеш мира в конце 0x%016x%n",
				repeats > 0 ? sorted[repeats / 2] : 0, repeats > 0 ? sorted[repeats - 1] : 0, hash);
		// стоимость одного снятия статистики (окно «Статистика»): снимается раз за кадр, на ходу не чаще 5 раз/с
		StatsCollector stats = new StatsCollector();
		World last = load(path, RUN_SEED);
		for (int i = 0; i < 20; i++)
			stats.sample(last); // прогрев
		long s0 = System.nanoTime();
		for (int i = 0; i < 100; i++)
			stats.sample(last);
		System.out.printf("статистика: %.3f мс на одно снятие точки%n", (System.nanoTime() - s0) / 1e6 / 100);
	}

	/** "organicHold=0,scanAlternate=1" -> параметры мира (ключи как в WorldParams.SPECS); пустая строка - умолчания */
	static WorldParams parseParams(String list)
	{
		if (list == null || list.isBlank())
			return null;
		java.util.Properties props = new java.util.Properties();
		for (String item : list.split(","))
		{
			String[] kv = item.split("=", 2);
			if (kv.length != 2)
				throw new IllegalArgumentException("Ожидается ключ=значение: " + item);
			props.setProperty(WorldParams.KEY_PREFIX + kv[0].trim(), kv[1].trim());
		}
		return WorldParams.load(props);
	}

	/**
	 * Сравнение двух наборов правил на одном дампе в ОДНОЙ JVM: повторы чередуются A, B, A, B, ..., поэтому
	 * дрейф скорости машины (другие процессы, нагрев) действует на обе стороны примерно одинаково.
	 * Печатает лучший результат и медиану каждой стороны и отношение A к B.
	 */
	static void compare(String file, int gens, int warmup, int repeats, String paramsA, String paramsB)
			throws IOException
	{
		Path path = Path.of(file);
		World first = load(path, RUN_SEED);
		ViewBasic view = new ViewBasic();
		JPanel canvas = new JPanel();
		canvas.setSize(first.width * World.cellSize() + 2, first.height * World.cellSize() + 2);
		WorldParams[] sets = { parseParams(paramsA), parseParams(paramsB) };
		String[] names = { "A (" + paramsA + ")", "B (" + paramsB + ")" };
		double[][] rates = new double[2][repeats];
		long[] hashes = new long[2];
		for (int side = 0; side < 2 && warmup > 0; side++)
		{
			runParams = sets[side];
			timed(load(path, RUN_SEED), warmup, view, canvas); // прогрев JIT обеих веток
		}
		for (int r = 0; r < repeats; r++)
		{
			for (int side = 0; side < 2; side++)
			{
				runParams = sets[side];
				World world = load(path, RUN_SEED);
				Result res = timed(world, gens, view, canvas);
				rates[side][r] = res.gens / res.totalSec();
				hashes[side] = WorldHash.of(world);
			}
			System.out.printf("  #%d: A %.1f пок/с, B %.1f пок/с%n", r + 1, rates[0][r], rates[1][r]);
		}
		double[] best = new double[2];
		double[] median = new double[2];
		for (int side = 0; side < 2; side++)
		{
			double[] sorted = rates[side].clone();
			Arrays.sort(sorted);
			best[side] = sorted[repeats - 1];
			median[side] = sorted[repeats / 2];
			System.out.printf("%s: лучший %.1f, медиана %.1f пок/с, хеш в конце 0x%016x%n", names[side], best[side],
					median[side], hashes[side]);
		}
		System.out.printf("ИТОГ: A/B по лучшему %.3f, по медиане %.3f%n", best[0] / best[1], median[0] / median[1]);
		runParams = null;
	}

	private record Result(int gens, long totalNs, long renderNs, int frames)
	{
		double totalSec()
		{
			return totalNs / 1e9;
		}
	}

	private static Result timed(World world, int gens, ViewBasic view, JPanel canvas)
	{
		long renderNs = 0;
		int frames = 0;
		long t0 = System.nanoTime();
		for (int done = 0; done < gens; done += RENDER_EVERY)
		{
			int n = Math.min(RENDER_EVERY, gens - done);
			world.runHeadless(n);
			long r0 = System.nanoTime();
			view.paint(world, canvas);
			renderNs += System.nanoTime() - r0;
			frames++;
		}
		return new Result(gens, System.nanoTime() - t0, renderNs, frames);
	}

	// ============================== счетчики ==============================

	private record Counts(int alive, int organic, int empty)
	{
		static Counts of(World world)
		{
			int alive = 0;
			int organic = 0;
			Cells s = world.cells;
			for (int c = 0; c < s.size; c++)
			{
				if (s.isEmpty(c))
					continue;
				if (s.alive[c] == Bot.LV_ALIVE)
					alive++;
				else
					organic++;
			}
			return new Counts(alive, organic, world.width * world.height - alive - organic);
		}

		@Override
		public String toString()
		{
			return String.format("живых %d, органики %d, пусто %d (всего объектов %d)", alive, organic, empty,
					alive + organic);
		}
	}
}
