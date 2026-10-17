package ru.cyberbiology.test.stats;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import ru.cyberbiology.test.Bot;
import ru.cyberbiology.test.World;
import ru.cyberbiology.test.view.ViewLineage;

/**
 * Юнит-тесты статистики (без окна): расчет точки, кольцевой буфер, сброс при смене мира, CSV, хеш генома.
 * Запуск: {@code gradlew.bat test --tests "*StatsTest*"}.
 */
class StatsTest
{
	static World newWorld()
	{
		return new World(null, 20, 10, 1);
	}

	static Bot put(World world, int x, int y, int alive, int health, int mineral, int r, int g, int b, int genomeFill)
	{
		Bot bot = new Bot(world);
		bot.x = x;
		bot.y = y;
		bot.alive = alive;
		bot.health = health;
		bot.mineral = mineral;
		bot.c_red = r;
		bot.c_green = g;
		bot.c_blue = b;
		Arrays.fill(bot.mind, (byte) genomeFill);
		world.matrix[x][y] = bot;
		return bot;
	}

	// ---------------------- расчет точки ----------------------

	@Test
	void computesPopulationOrganicAveragesAndShares()
	{
		World world = newWorld();
		world.generation = 77;
		put(world, 0, 0, Bot.LV_ALIVE, 100, 10, 200, 50, 50, 1); // хищник
		put(world, 1, 0, Bot.LV_ALIVE, 300, 30, 50, 200, 50, 1); // фотосинтез, тот же геном
		put(world, 2, 0, Bot.LV_ALIVE, 200, 20, 50, 50, 200, 2); // минералы, другой геном
		put(world, 3, 0, Bot.LV_ALIVE, 400, 40, 170, 170, 170, 3); // ничья -> фотосинтез
		put(world, 4, 0, Bot.LV_ORGANIC_SINK, 0, 0, 0, 0, 0, 9);
		put(world, 5, 0, Bot.LV_ORGANIC_HOLD, 0, 0, 0, 0, 0, 9);

		StatsSample s = new StatsCollector().compute(world);

		assertEquals(77, s.generation());
		assertEquals(4, s.population());
		assertEquals(2, s.organic());
		assertEquals(250.0, s.avgHealth(), 1e-9);
		assertEquals(25.0, s.avgMineral(), 1e-9);
		assertEquals(3, s.distinctGenomes()); // живые: геномы 1, 1, 2, 3
		assertEquals(0.25, s.predatorShare(), 1e-9);
		assertEquals(0.50, s.plantShare(), 1e-9);
		assertEquals(0.25, s.mineralShare(), 1e-9);
	}

	@Test
	void emptyWorldGivesZerosWithoutNaN()
	{
		StatsSample s = new StatsCollector().compute(newWorld());
		assertEquals(0, s.population());
		assertEquals(0, s.distinctGenomes());
		assertEquals(0.0, s.avgHealth());
		assertEquals(0.0, s.plantShare());
	}

	@Test
	void distinctGenomesCountsAcrossTableGrowth()
	{
		// больше, чем начальная таблица на 1024 ячейки (порог роста - 512 геномов)
		World world = new World(null, 100, 20, 1);
		int distinct = 0;
		for (int x = 0; x < 100; x++)
			for (int y = 0; y < 20; y++)
			{
				Bot bot = put(world, x, y, Bot.LV_ALIVE, 10, 0, 0, 255, 0, 0);
				bot.mind[0] = (byte) (x % 50);
				bot.mind[1] = (byte) (y % 20); // 50 * 20 = 1000 различных пар, каждая дважды
			}
		distinct = 50 * 20;
		assertEquals(distinct, new StatsCollector().compute(world).distinctGenomes());
	}

	@Test
	void computeLeavesCollectorReusable()
	{
		StatsCollector c = new StatsCollector();
		World a = newWorld();
		put(a, 0, 0, Bot.LV_ALIVE, 1, 0, 0, 255, 0, 5);
		assertEquals(1, c.compute(a).distinctGenomes());
		assertEquals(1, c.compute(a).distinctGenomes()); // таблица очищена между вызовами
	}

	// ---------------------- кольцевой буфер ----------------------

	private static World worldAt(int generation)
	{
		World world = newWorld();
		world.generation = generation;
		put(world, 0, 0, Bot.LV_ALIVE, generation, 0, 0, 255, 0, 1);
		return world;
	}

	@Test
	void ringBufferKeepsNewestSamplesInOrder()
	{
		StatsCollector c = new StatsCollector(5);
		World world = newWorld();
		put(world, 0, 0, Bot.LV_ALIVE, 1, 0, 0, 255, 0, 1);
		for (int g = 1; g <= 12; g++)
		{
			world.generation = g;
			c.sample(world);
		}
		StatsSample[] data = c.snapshot();
		assertEquals(5, data.length);
		assertEquals(5, c.size());
		assertArrayEquals(new int[] { 8, 9, 10, 11, 12 }, Arrays.stream(data).mapToInt(StatsSample::generation).toArray());
	}

	@Test
	void sameGenerationReplacesLastSample()
	{
		StatsCollector c = new StatsCollector(5);
		World world = newWorld();
		world.generation = 3;
		put(world, 0, 0, Bot.LV_ALIVE, 100, 0, 0, 255, 0, 1);
		c.sample(world);
		put(world, 1, 0, Bot.LV_ALIVE, 100, 0, 0, 255, 0, 1); // правка мира на паузе
		c.sample(world);
		assertEquals(1, c.size());
		assertEquals(2, c.snapshot()[0].population());
	}

	@Test
	void historyResetsWhenGenerationGoesBackOrWorldChanges()
	{
		StatsCollector c = new StatsCollector(10);
		World world = newWorld();
		put(world, 0, 0, Bot.LV_ALIVE, 1, 0, 0, 255, 0, 1);
		world.generation = 10;
		c.sample(world);
		world.generation = 11;
		c.sample(world);
		world.generation = 2; // откат (например, загрузка снимка в тот же мир)
		c.sample(world);
		assertEquals(1, c.size());

		World other = worldAt(50); // новый мир - история обнуляется, даже если поколение больше
		c.sample(other);
		assertEquals(1, c.size());
		assertEquals(50, c.snapshot()[0].generation());
	}

	@Test
	void onFrameThrottlesOnlyWhileRunning()
	{
		StatsCollector c = new StatsCollector(10);
		World world = newWorld();
		put(world, 0, 0, Bot.LV_ALIVE, 1, 0, 0, 255, 0, 1);
		long t = 1_000_000_000L;
		world.generation = 1;
		c.onFrame(world, false, t); // первая точка
		world.generation = 2;
		c.onFrame(world, false, t + StatsCollector.MIN_INTERVAL_NANOS / 2); // слишком рано
		assertEquals(1, c.size());
		world.generation = 3;
		c.onFrame(world, false, t + StatsCollector.MIN_INTERVAL_NANOS + 1); // можно
		assertEquals(2, c.size());
		world.generation = 4;
		c.onFrame(world, true, t + StatsCollector.MIN_INTERVAL_NANOS + 2); // на паузе - всегда
		assertEquals(3, c.size());
	}

	@Test
	void clearEmptiesHistory()
	{
		StatsCollector c = new StatsCollector(3);
		c.sample(worldAt(1));
		c.clear();
		assertEquals(0, c.size());
		assertEquals(0, c.snapshot().length);
	}

	// ---------------------- CSV ----------------------

	@Test
	void csvHasHeaderAndLocaleIndependentRows() throws IOException
	{
		StatsSample[] data = {
				new StatsSample(10, 5, 7, 123.4567, 8.5, 3, 0.2, 0.5, 0.3),
				new StatsSample(20, 0, 0, 0, 0, 0, 0, 0, 0) };
		StringWriter out = new StringWriter();
		StatsCsv.write(data, out);
		String[] lines = out.toString().split("\n");
		assertEquals(3, lines.length);
		assertEquals("generation,population,organic,avg_health,avg_mineral,distinct_genomes,predator_share,plant_share,mineral_share",
				lines[0]);
		assertEquals("10,5,7,123.457,8.500,3,0.20000,0.50000,0.30000", lines[1]);
		assertEquals("20,0,0,0.000,0.000,0,0.00000,0.00000,0.00000", lines[2]);
	}

	@Test
	void csvOfEmptyHistoryIsHeaderOnly() throws IOException
	{
		StringWriter out = new StringWriter();
		StatsCsv.write(new StatsSample[0], out);
		assertEquals(StatsCsv.HEADER + "\n", out.toString());
	}

	// ---------------------- хеш генома и родословная ----------------------

	@Test
	void genomeHashEqualForEqualGenomesAndSensitiveToOneGene()
	{
		byte[] a = new byte[Bot.MIND_SIZE];
		Arrays.fill(a, (byte) 25);
		byte[] b = a.clone();
		assertEquals(GenomeHash.of(a), GenomeHash.of(b));
		Set<Long> hashes = new HashSet<>();
		hashes.add(GenomeHash.of(a));
		for (int i = 0; i < Bot.MIND_SIZE; i++)
		{
			b = a.clone();
			b[i] = 26;
			hashes.add(GenomeHash.of(b));
		}
		assertEquals(1 + Bot.MIND_SIZE, hashes.size());
	}

	@Test
	void lineageColourDependsOnlyOnGenome()
	{
		byte[] genome = new byte[Bot.MIND_SIZE];
		Arrays.fill(genome, (byte) 25);
		int c1 = ViewLineage.colorOf(GenomeHash.of(genome));
		int c2 = ViewLineage.colorOf(GenomeHash.of(genome.clone()));
		assertEquals(c1, c2);
		genome[7] = 3;
		assertNotEquals(c1, ViewLineage.colorOf(GenomeHash.of(genome)));
		assertEquals(0, c1 & 0xFF000000); // только RGB
	}

	@Test
	void lineageColoursAreNeitherWhiteNorOrganicGrey()
	{
		for (long h = 0; h < 5000; h++)
		{
			int rgb = ViewLineage.colorOf(GenomeHash.of(new byte[] { (byte) h, (byte) (h >> 8), 0, 0, 0, 0, 0, 0 }));
			int r = rgb >> 16 & 0xFF, g = rgb >> 8 & 0xFF, b = rgb & 0xFF;
			int spread = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
			assertTrue(spread >= 60, "цвет слишком бледный: " + Integer.toHexString(rgb));
		}
	}
}
