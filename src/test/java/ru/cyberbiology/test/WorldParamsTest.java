package ru.cyberbiology.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Properties;

import org.junit.jupiter.api.Test;

/**
 * Тесты параметров мира ({@link WorldParams}).
 *
 * Запуск: {@code gradlew.bat test --tests "*WorldParamsTest*"} (в Linux/macOS: ./gradlew).
 */
class WorldParamsTest
{
	private static World newWorld(WorldParams params)
	{
		World world = GeneTest.newWorld();
		if (params != null)
			world.setParams(params);
		return world;
	}

	private static Bot findOther(World world, Bot except)
	{
		for (Bot b : world.bots())
				if (!b.equals(except))
					return b;
		return null;
	}

	// ---------------------- умолчания = прежнее поведение ----------------------

	@Test
	void headlessWorldUsesDefaults()
	{
		World world = new World(null, 10, 10, 1);
		assertTrue(world.getParams().sameAs(WorldParams.defaults()));
	}

	@Test
	void defaultsGiveTheExpectedHash()
	{
		// явно заданные умолчания и умолчания, прошедшие через файл настроек, не меняют мир
		WorldParams viaFile = new WorldParams();
		Properties props = new Properties();
		WorldParams.defaults().store(props);
		viaFile = WorldParams.load(props);

		World world = new World(null, DeterminismTest.WIDTH, DeterminismTest.HEIGHT, DeterminismTest.SEED);
		world.setParams(viaFile);
		world.generateAdam();
		world.runHeadless(DeterminismTest.GENERATIONS);
		assertEquals(DeterminismTest.EXPECTED_HASH, WorldHash.of(world));
	}

	@Test
	void changedParamsChangeTheWorld()
	{
		WorldParams p = WorldParams.defaults();
		p.divisionThreshold = 400;
		World world = new World(null, DeterminismTest.WIDTH, DeterminismTest.HEIGHT, DeterminismTest.SEED);
		world.setParams(p);
		world.generateAdam();
		world.runHeadless(DeterminismTest.GENERATIONS);
		assertNotEquals(DeterminismTest.EXPECTED_HASH, WorldHash.of(world));
	}

	// ---------------------- файл настроек ----------------------

	@Test
	void storeAndLoadRoundTrip()
	{
		WorldParams p = WorldParams.defaults();
		p.divisionThreshold = 500;
		p.mutationChance = 0.5;
		p.mineralBand2Num = 3;
		p.mineralToEnergyRate = 7;
		Properties props = new Properties();
		p.store(props);
		assertTrue(p.sameAs(WorldParams.load(props)));
		assertEquals("500", props.getProperty("world.divisionThreshold"));
	}

	@Test
	void loadIgnoresMissingGarbageAndOutOfRange()
	{
		Properties props = new Properties();
		props.setProperty("world.stepCost", "abc"); // мусор -> умолчание
		props.setProperty("world.mutationChance", "7"); // выше границы -> граница
		props.setProperty("world.mineralBand1Den", "0"); // деление на ноль недопустимо -> 1
		props.setProperty("world.divisionCost", "200,0"); // запятая как разделитель
		WorldParams p = WorldParams.load(props);
		assertEquals(3, p.stepCost);
		assertEquals(1.0, p.mutationChance);
		assertEquals(1, p.mineralBand1Den);
		assertEquals(200, p.divisionCost);
		assertEquals(999, p.divisionThreshold); // нет в файле -> умолчание
		assertTrue(WorldParams.load(null).sameAs(WorldParams.defaults()));
	}

	@Test
	void setParamsTakesACopy()
	{
		WorldParams p = WorldParams.defaults();
		World world = newWorld(p);
		p.stepCost = 50; // правка исходного объекта не должна влиять на мир
		assertEquals(3, world.getParams().stepCost);
	}

	// ---------------------- параметры меняют правила ----------------------

	@Test
	void lowerDivisionThresholdMakesBotDivide()
	{
		// при умолчаниях 600 + 11 < 999: деления нет
		World normal = newWorld(null);
		Bot a = GeneTest.put(normal, 5, 0, 600, Bot.LV_ALIVE);
		normal.runHeadless(1);
		assertNull(findOther(normal, a));

		WorldParams p = WorldParams.defaults();
		p.divisionThreshold = 500;
		p.divisionCost = 100;
		World low = newWorld(p);
		Bot b = GeneTest.put(low, 5, 0, 600, Bot.LV_ALIVE);
		low.runHeadless(1);
		// 600 + 11 = 611 > 500: деление за 100, пополам, затем -3
		assertEquals((611 - 100) / 2 - 3, b.getHealth());
		Bot child = findOther(low, b);
		assertNotNull(child);
		assertEquals((611 - 100) / 2, child.getHealth());
	}

	@Test
	void stepCostAndSunAreConfigurable()
	{
		WorldParams p = WorldParams.defaults();
		p.stepCost = 10;
		p.sunBase = 20;
		p.sunSlope = 0;
		World world = newWorld(p);
		Bot bot = GeneTest.put(world, 5, 80, 100, Bot.LV_ALIVE); // y=80: раньше солнца не было
		world.runHeadless(1);
		assertEquals(100 + 20 - 10, bot.getHealth());
	}

	@Test
	void mineralBandsAndCapAreConfigurable()
	{
		WorldParams p = WorldParams.defaults();
		p.mineralBand1Num = 1;
		p.mineralBand1Den = 4; // минералы глубже четверти высоты (y > 25)
		p.mineralGain = 5;
		p.mineralCap = 7;
		World world = newWorld(p);
		Bot high = GeneTest.put(world, 2, 20, 500, Bot.LV_ALIVE);
		Bot mid = GeneTest.put(world, 5, 30, 500, Bot.LV_ALIVE);   // только 1-я зона: +5
		Bot low = GeneTest.put(world, 8, 90, 500, Bot.LV_ALIVE);   // все 3 зоны: +15, но предел 7
		world.runHeadless(1);
		assertEquals(0, high.getMineral());
		assertEquals(5, mid.getMineral());
		assertEquals(7, low.getMineral());
	}

	@Test
	void organicEnergyAndEatCostAreConfigurable()
	{
		WorldParams p = WorldParams.defaults();
		p.organicEnergy = 250;
		p.eatCost = 10;
		World world = newWorld(p);
		Bot bot = GeneTest.put(world, 5, 50, 500, Bot.LV_ALIVE);
		bot.setGene(0, GeneTest.EAT_ABSOLUTE);
		bot.setGene(1, 3);
		GeneTest.put(world, 6, 50, 0, Bot.LV_ORGANIC_HOLD);
		world.runHeadless(1);
		assertEquals(500 - 10 + 250 - 3, bot.getHealth());
	}

	@Test
	void zeroMutationChanceCopiesGenomeExactly()
	{
		WorldParams p = WorldParams.defaults();
		p.mutationChance = 0;
		World world = newWorld(p);
		Bot parent = GeneTest.put(world, 5, 0, 1000, Bot.LV_ALIVE);
		for (int i = 0; i < 20; i++)
		{
			parent.setHealth(1000);
			world.runHeadless(1);
		}
		for (Bot b : world.bots())
				if (b != null && b.getAlive() == Bot.LV_ALIVE)
					assertTrue(java.util.Arrays.equals(parent.getMind(), b.getMind()));
	}

	@Test
	void kinshipThresholdIsConfigurable()
	{
		WorldParams p = WorldParams.defaults();
		p.kinshipMaxDiff = 3;
		World world = newWorld(p);
		Bot a = world.newBot(1, 0);
		Bot b = world.newBot(2, 0);
		b.setGene(1, 5);
		b.setGene(20, 5);
		b.setGene(40, 5);
		assertEquals(1, a.isRelative(b), "3 отличия при пороге 3 - родня");
		b.setGene(60, 5);
		assertEquals(0, a.isRelative(b), "4 отличия - уже нет");
		p.kinshipMaxDiff = 0;
		world.setParams(p);
		Bot c = world.newBot(3, 0);
		assertEquals(1, a.isRelative(c));
		c.setGene(9, 5);
		assertEquals(0, a.isRelative(c));
	}

	@Test
	void mineralToEnergyIsConfigurable()
	{
		WorldParams p = WorldParams.defaults();
		p.mineralToEnergyRate = 6;
		p.mineralToEnergyMax = 50;
		World world = newWorld(p);
		Bot bot = GeneTest.put(world, 5, 90, 100, Bot.LV_ALIVE);
		bot.setMineral(80);
		world.getParams(); // без изменений
		bot.mineral2Energy();
		// 80 > 50: преобразуется 50 минералов по 6
		assertEquals(100 + 300, bot.getHealth());
		assertEquals(30, bot.getMineral());
		bot.mineral2Energy(); // 30 <= 50: все оставшиеся
		assertEquals(100 + 300 + 180, bot.getHealth());
		assertEquals(0, bot.getMineral());
	}
}
