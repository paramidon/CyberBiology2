package ru.cyberbiology.test;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import ru.cyberbiology.test.tools.GenomePresets;
import ru.cyberbiology.test.tools.WorldEdits;

/**
 * T14: эталонные хеши, снятые на прежней реализации мира (объекты {@code Bot} в матрице {@code Bot[x][y]})
 * до перехода на плоские массивы. Проверяют, что новая раскладка памяти ведет себя ровно так же
 * при разных параметрах правил и при правках инструментами (ластик, органика, бот) посреди прогона,
 * в том числе с исчезновением органики, чередованием обхода, без LV_ORGANIC_HOLD и с сезонами.
 *
 * Если хеш изменился без СПЕЦИАЛЬНОГО изменения правил - поведение сломано, исправлять код, а не хеш.
 */
class GoldenHashTest
{
	static final int W = 160;
	static final int H = 100;
	static final int GENS = 1500;

	private static long run(String params, boolean fixed, boolean edits)
	{
		World world = new World(null, W, H, 2024);
		world.fixedRules = fixed;
		WorldParams p = Bench.parseParams(params);
		if (p != null)
			world.setParams(p);
		world.generateAdam();
		world.runHeadless(GENS / 2);
		if (edits)
			applyEdits(world);
		world.runHeadless(GENS / 2);
		return WorldHash.of(world);
	}

	/** Правки как у инструментов: стереть полосу, насыпать органики, поставить ботов с разными геномами */
	private static void applyEdits(World world)
	{
		for (int x = 10; x < 60; x++)
			for (int y = 30; y < 34; y++)
				WorldEdits.erase(world, x, y);
		for (int x = 70; x < 110; x++)
			for (int y = 5; y < 9; y++)
				WorldEdits.placeOrganic(world, x, y);
		byte[] g = GenomePresets.predator();
		for (int x = 0; x < W; x += 7)
			WorldEdits.placeBot(world, x, 2, g);
		world.runHeadless(1);
		for (int x = 0; x < W; x += 3)
			WorldEdits.erase(world, x, H - 1);
	}

	private static void check(long expected, long actual, String what)
	{
		assertEquals(expected, actual, () -> String.format("%s: actual = 0x%016xL", what, actual));
	}

	@Test
	void defaults()
	{
		check(0x3bf35acf60856054L, run("", true, false), "умолчания");
	}

	@Test
	void defaultsWithEdits()
	{
		check(0x445c807a77c69fb6L, run("", true, true), "умолчания + правки");
	}

	@Test
	void oldRulesWithEdits()
	{
		check(0xaebfe3425938e2bfL, run("", false, true), "прежние правила + правки");
	}

	@Test
	void decayAndAlternateScan()
	{
		check(0xb687549698225961L, run("organicLifetime=300,scanAlternate=1", true, true), "исчезновение органики + чередование");
	}

	@Test
	void noHold()
	{
		check(0x144d8f6d9efb86e3L, run("organicHold=0,organicLifetime=150", true, true), "без LV_ORGANIC_HOLD");
	}

	@Test
	void seasonsAndOtherParams()
	{
		check(0xa7809df02eb3f583L, run("seasons=1,seasonPeriod=400,mutationChance=0.5,kinshipMaxDiff=3,mineralBand1Num=1,mineralBand1Den=3,mineralCap=500,divisionThreshold=700",
				true, true), "сезоны и другие параметры");
	}

	/** Полный мир бенчмарка (если файл есть): 300 поколений с зерном 1 */
	@Test
	void benchDump() throws Exception
	{
		Path dump = Path.of(Bench.DEFAULT_FILE);
		Assumptions.assumeTrue(Files.exists(dump), "нет " + dump + " (gradlew bench --args=dump)");
		World world = Bench.load(dump, 1);
		world.runHeadless(300);
		check(0x4fc41b161c99b01bL, WorldHash.of(world), "дамп бенчмарка");
	}
}
