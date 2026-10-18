package ru.cyberbiology.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Properties;

import org.junit.jupiter.api.Test;

/**
 * Тесты сезонов (T10): солнце колеблется как {@code sun(t) = 1 + A*sin(2*pi*t/period)}.
 *
 * Запуск: {@code gradlew.bat test --tests "*SeasonsTest*"} (в Linux/macOS: ./gradlew).
 */
class SeasonsTest
{
	private static final double EPS = 1e-9;

	private static WorldParams seasons(double amplitude, int period)
	{
		WorldParams p = WorldParams.defaults();
		p.seasons = true;
		p.seasonAmplitude = amplitude;
		p.seasonPeriod = period;
		return p;
	}

	// ---------------------- выключенные сезоны не меняют мир ----------------------

	@Test
	void offMultiplierIsExactlyOne()
	{
		WorldParams p = WorldParams.defaults();
		p.seasonAmplitude = 0.9; // при выключенных сезонах амплитуда и период не действуют
		p.seasonPeriod = 77;
		for (int t = 0; t < 5000; t += 37)
			assertEquals(1.0, p.sunScale(t));
	}

	@Test
	void offIgnoresAmplitudeAndPeriodInTheHash()
	{
		// та же проверка, что DeterminismTest: при выключенных сезонах хеш прежний
		WorldParams p = WorldParams.defaults();
		p.seasonAmplitude = 0.9;
		p.seasonPeriod = 77;
		World world = new World(null, DeterminismTest.WIDTH, DeterminismTest.HEIGHT, DeterminismTest.SEED);
		world.setParams(p);
		world.generateAdam();
		world.runHeadless(DeterminismTest.GENERATIONS);
		assertEquals(DeterminismTest.EXPECTED_HASH, WorldHash.of(world));
		assertEquals(1.0, world.sunScale);
	}

	@Test
	void zeroAmplitudeGivesTheLegacyHash()
	{
		// сезоны включены, но амплитуда 0: солнце постоянно, мир тот же, что без сезонов
		World world = new World(null, DeterminismTest.WIDTH, DeterminismTest.HEIGHT, DeterminismTest.SEED);
		world.setParams(seasons(0, 500));
		world.generateAdam();
		world.runHeadless(DeterminismTest.GENERATIONS);
		assertEquals(DeterminismTest.EXPECTED_HASH, WorldHash.of(world));
	}

	@Test
	void seasonsChangeTheWorld()
	{
		World world = new World(null, DeterminismTest.WIDTH, DeterminismTest.HEIGHT, DeterminismTest.SEED);
		world.setParams(seasons(0.5, 1000));
		world.generateAdam();
		world.runHeadless(DeterminismTest.GENERATIONS);
		assertTrue(WorldHash.of(world) != DeterminismTest.EXPECTED_HASH);
	}

	// ---------------------- формула множителя ----------------------

	@Test
	void multiplierAtKnownPhases()
	{
		WorldParams p = seasons(0.5, 1000);
		assertEquals(1.0, p.sunScale(0), EPS);     // начало периода: обычное солнце
		assertEquals(1.5, p.sunScale(250), EPS);   // пик: 1 + A
		assertEquals(1.0, p.sunScale(500), EPS);
		assertEquals(0.5, p.sunScale(750), EPS);   // впадина: 1 - A
		assertEquals(1.0, p.sunScale(1000), EPS);  // период повторяется
		assertEquals(1.5, p.sunScale(1250), EPS);

		p.seasonAmplitude = 1.0;                    // полная амплитуда: ночь без солнца
		assertEquals(0.0, p.sunScale(750), EPS);
	}

	@Test
	void multiplierIsPeriodicAndBounded()
	{
		WorldParams p = seasons(0.3, 123);
		for (int t = 0; t < 1000; t++)
		{
			double s = p.sunScale(t);
			assertTrue(s >= 0.7 - EPS && s <= 1.3 + EPS, "t=" + t + " s=" + s);
			assertEquals(s, p.sunScale(t + 123), EPS);
		}
	}

	@Test
	void seasonParamsSurviveTheSettingsFile()
	{
		WorldParams p = seasons(0.3, 500);
		Properties props = new Properties();
		p.store(props);
		assertEquals("1", props.getProperty("world.seasons"));
		WorldParams back = WorldParams.load(props);
		assertTrue(back.sameAs(p));
		assertTrue(back.seasons);
		assertEquals(500, back.seasonPeriod);
	}

	// ---------------------- мир: поколение за поколением ----------------------

	/** Энергия за ход одного бота на поверхности (фотосинтез), по поколениям. */
	private static int[] surfaceGains(WorldParams p, int generations)
	{
		World world = GeneTest.newWorld();
		world.setParams(p);
		Bot bot = GeneTest.put(world, 5, 0, 100, Bot.LV_ALIVE);
		int[] gains = new int[generations];
		for (int g = 0; g < generations; g++)
		{
			int before = bot.getHealth();
			world.runHeadless(1);
			gains[g] = bot.getHealth() - before;
		}
		return gains;
	}

	@Test
	void photosynthesisOffIsConstant()
	{
		WorldParams p = WorldParams.defaults();
		p.divisionThreshold = 100000; // чтобы бот не делился
		int[] gains = surfaceGains(p, 200);
		for (int g : gains)
			assertEquals(11 - 3, g); // +11 солнца у поверхности, -3 за ход
	}

	@Test
	void photosynthesisWithSeasonsOscillates()
	{
		WorldParams p = seasons(0.5, 200);
		p.divisionThreshold = 100000;
		int[] gains = surfaceGains(p, 200);

		int min = Integer.MAX_VALUE;
		int max = Integer.MIN_VALUE;
		long total = 0;
		for (int g = 0; g < gains.length; g++)
		{
			// солнечная часть = round(11 * sun(g)), плата за ход 3
			assertEquals(Math.round(11 * p.sunScale(g)) - 3, gains[g], "поколение " + g);
			min = Math.min(min, gains[g]);
			max = Math.max(max, gains[g]);
			total += gains[g];
		}
		assertTrue(max - min >= 8, "размах энергии за ход: " + min + ".." + max);

		// полный период: среднее солнце = 1, суммарно почти как без сезонов (2200 - 600)
		long offTotal = 200 * (11 - 3);
		assertTrue(Math.abs(total - offTotal) <= 100, "за период: " + total + " против " + offTotal);

		// первая половина периода (sin > 0) светлее второй: разница около 700 энергии
		long firstHalf = 0;
		long secondHalf = 0;
		for (int g = 0; g < 100; g++)
			firstHalf += gains[g];
		for (int g = 100; g < 200; g++)
			secondHalf += gains[g];
		assertTrue(firstHalf - secondHalf > 300, "светлая половина " + firstHalf + ", темная " + secondHalf);
	}

	@Test
	void healthGrowFollowsTheSun()
	{
		// у поверхности isHealthGrow = 10 * sun(t): при обычном солнце растет (1), в сильную впадину - нет (2)
		World world = GeneTest.newWorld();
		Bot bot = GeneTest.put(world, 5, 0, 100, Bot.LV_ALIVE);
		world.sunScale = 1.0;
		assertEquals(1, bot.isHealthGrow());
		world.sunScale = 0.2; // 10 * 0.2 = 2 < 3
		assertEquals(2, bot.isHealthGrow());
	}
}
