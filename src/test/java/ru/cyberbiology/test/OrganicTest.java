package ru.cyberbiology.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import ru.cyberbiology.test.tools.WorldEdits;

/**
 * Тесты T8: лежащая органика (LV_ORGANIC_HOLD), исчезновение органики и чередование порядка обхода.
 * Мир без окна (см. {@link GeneTest}); дно мира: y = H - 1.
 *
 * Запуск: {@code gradlew.bat test --tests "*OrganicTest*"}.
 */
class OrganicTest
{
	static final int W = GeneTest.W;
	static final int H = GeneTest.H;
	static final int FLOOR = H - 1;

	private static World newWorld(WorldParams params)
	{
		World world = GeneTest.newWorld();
		if (params != null)
			world.setParams(params);
		return world;
	}

	private static WorldParams params()
	{
		return WorldParams.defaults();
	}

	// ---------------------- LV_ORGANIC_HOLD ----------------------

	@Test
	void organicOnTheFloorBecomesHoldAndStaysThere()
	{
		World world = newWorld(null);
		Bot organic = GeneTest.put(world, 5, FLOOR - 2, 0, Bot.LV_ORGANIC_SINK);
		world.runHeadless(1);
		assertEquals(FLOOR - 1, organic.getY());
		assertEquals(Bot.LV_ORGANIC_SINK, organic.getAlive(), "ещё падает");
		world.runHeadless(1);
		assertEquals(FLOOR, organic.getY());
		assertEquals(Bot.LV_ORGANIC_SINK, organic.getAlive(), "дошла до дна, но упёрлась только при следующей попытке");
		world.runHeadless(1);
		assertEquals(Bot.LV_ORGANIC_HOLD, organic.getAlive());
		world.runHeadless(5);
		assertEquals(Bot.LV_ORGANIC_HOLD, organic.getAlive());
		assertEquals(organic, world.getBot(5, FLOOR));
	}

	@Test
	void holdIsOffWhenFlagIsOff()
	{
		WorldParams p = params();
		p.organicHold = false;
		World world = newWorld(p);
		Bot organic = GeneTest.put(world, 5, FLOOR, 0, Bot.LV_ORGANIC_SINK);
		world.runHeadless(3);
		assertEquals(Bot.LV_ORGANIC_SINK, organic.getAlive());
	}

	@Test
	void organicOnTopOfAnotherBecomesHold()
	{
		World world = newWorld(null);
		Bot bottom = GeneTest.put(world, 5, FLOOR, 0, Bot.LV_ORGANIC_SINK);
		Bot top = GeneTest.put(world, 5, FLOOR - 1, 0, Bot.LV_ORGANIC_SINK);
		world.runHeadless(2);
		assertEquals(Bot.LV_ORGANIC_HOLD, bottom.getAlive());
		assertEquals(Bot.LV_ORGANIC_HOLD, top.getAlive());
	}

	@Test
	void holdOrganicWakesWhenTheBotBelowIsErased()
	{
		World world = newWorld(null);
		Bot blocker = GeneTest.put(world, 5, 51, 500, Bot.LV_ALIVE);
		Bot organic = GeneTest.put(world, 5, 50, 0, Bot.LV_ORGANIC_SINK);
		world.runHeadless(1);
		assertEquals(Bot.LV_ORGANIC_HOLD, organic.getAlive());

		WorldEdits.erase(world, 5, 51); // инструмент "Ластик" (T6) освобождает клетку
		assertNull(world.getBot(5, 51));
		assertEquals(Bot.LV_ORGANIC_SINK, organic.getAlive());
		world.runHeadless(1);
		assertEquals(51, organic.getY());
	}

	@Test
	void holdOrganicWakesWhenTheBotBelowMovesAway()
	{
		World world = newWorld(null);
		Bot blocker = GeneTest.put(world, 5, 51, 500, Bot.LV_ALIVE);
		Bot organic = GeneTest.put(world, 5, 50, 0, Bot.LV_ORGANIC_SINK);
		world.runHeadless(1);
		assertEquals(Bot.LV_ORGANIC_HOLD, organic.getAlive());

		blocker.move(3, 1); // шаг в сторону (абсолютное направление 3 - вправо)
		assertEquals(Bot.LV_ORGANIC_SINK, organic.getAlive());
		world.runHeadless(1);
		assertEquals(51, organic.getY());
	}

	@Test
	void holdOrganicWakesWhenTheOrganicBelowIsEaten()
	{
		World world = newWorld(null);
		Bot eater = GeneTest.put(world, 4, 51, 500, Bot.LV_ALIVE); // слева-снизу от верхней органики
		eater.setGene(0, GeneTest.EAT_ABSOLUTE);
		eater.setGene(1, 3); // вправо: съесть нижнюю органику
		GeneTest.put(world, 5, 51, 0, Bot.LV_ORGANIC_HOLD);
		Bot above = GeneTest.put(world, 5, 50, 0, Bot.LV_ORGANIC_HOLD);
		world.runHeadless(1);
		assertNull(world.getBot(5, 51), "нижняя органика съедена");
		assertEquals(Bot.LV_ORGANIC_SINK, above.getAlive(), "верхняя проснулась");
		world.runHeadless(1);
		assertEquals(51, above.getY());
	}

	@Test
	void columnCollapsesOneCellPerGenerationLikeBefore()
	{
		// стопка из трёх органик на дне, стираем нижнюю: верхние опускаются по одной клетке за поколение, как без HOLD
		for (boolean hold : new boolean[] { true, false })
		{
			WorldParams p = params();
			p.organicHold = hold;
			World world = newWorld(p);
			Bot a = GeneTest.put(world, 5, FLOOR, 0, Bot.LV_ORGANIC_SINK);
			Bot b = GeneTest.put(world, 5, FLOOR - 1, 0, Bot.LV_ORGANIC_SINK);
			Bot c = GeneTest.put(world, 5, FLOOR - 2, 0, Bot.LV_ORGANIC_SINK);
			world.runHeadless(5);
			WorldEdits.erase(world, 5, FLOOR);
			world.runHeadless(1);
			assertEquals(FLOOR, b.getY(), "hold=" + hold);
			assertEquals(FLOOR - 2, c.getY(), "hold=" + hold);
			world.runHeadless(1);
			assertEquals(FLOOR, b.getY(), "hold=" + hold);
			assertEquals(FLOOR - 1, c.getY(), "hold=" + hold);
			assertNotNull(a);
		}
	}

	@Test
	void turningHoldOffWakesEverything()
	{
		World world = newWorld(null);
		Bot organic = GeneTest.put(world, 5, FLOOR, 0, Bot.LV_ORGANIC_SINK);
		world.runHeadless(2);
		assertEquals(Bot.LV_ORGANIC_HOLD, organic.getAlive());

		WorldParams p = params();
		p.organicHold = false;
		world.setParams(p);
		world.runHeadless(1);
		assertEquals(Bot.LV_ORGANIC_SINK, organic.getAlive());
	}

	@Test
	void wakeAllOrganicTurnsHoldIntoSink()
	{
		World world = newWorld(null);
		Bot organic = GeneTest.put(world, 5, 10, 0, Bot.LV_ORGANIC_HOLD); // как в старом снимке: лежит над пустотой
		Bot alive = GeneTest.put(world, 6, 10, 100, Bot.LV_ALIVE);
		world.wakeAllOrganic();
		assertEquals(Bot.LV_ORGANIC_SINK, organic.getAlive());
		assertEquals(Bot.LV_ALIVE, alive.getAlive());
		world.runHeadless(1);
		assertEquals(11, organic.getY());
	}

	/** Главная проверка: HOLD ничего не меняет в ходе мира (хеш тот же), но лежащая органика действительно есть. */
	@Test
	void holdDoesNotChangeTheWorld()
	{
		World on = DeterminismTest.run(DeterminismTest.SEED);
		WorldParams p = params();
		p.organicHold = false;
		World off = new World(null, DeterminismTest.WIDTH, DeterminismTest.HEIGHT, DeterminismTest.SEED);
		off.setParams(p);
		off.generateAdam();
		off.runHeadless(DeterminismTest.GENERATIONS);

		assertEquals(WorldHash.of(off), WorldHash.of(on));
		assertEquals(0, count(off, Bot.LV_ORGANIC_HOLD), "без флага HOLD не появляется");
		int held = count(on, Bot.LV_ORGANIC_HOLD);
		int sinking = count(on, Bot.LV_ORGANIC_SINK);
		assertTrue(held > 20, "лежащей органики: " + held);
		assertTrue(held > sinking, "лежащая органика должна преобладать: " + held + " против " + sinking);
	}

	private static int count(World world, int alive)
	{
		int n = 0;
		for (Bot b : world.bots())
				if (b != null && b.getAlive() == alive)
					n++;
		return n;
	}

	// ---------------------- исчезновение органики ----------------------

	@Test
	void decayIsOffByDefault()
	{
		World world = newWorld(null);
		Bot organic = GeneTest.put(world, 5, FLOOR, 0, Bot.LV_ORGANIC_SINK);
		world.runHeadless(2000);
		assertEquals(organic, world.getBot(5, FLOOR));
	}

	@Test
	void organicDisappearsAfterItsLifetime()
	{
		WorldParams p = params();
		p.organicLifetime = 10;
		World world = newWorld(p);
		Bot organic = GeneTest.put(world, 5, FLOOR, 0, Bot.LV_ORGANIC_SINK);
		organic.setMineral(500);
		WorldEdits.placeOrganic(world, 7, FLOOR); // правка мира: отсчёт срока у неё тоже идёт
		world.runHeadless(10);
		assertEquals(organic, world.getBot(5, FLOOR), "срок ещё не вышел");
		assertNotNull(world.getBot(7, FLOOR));
		world.runHeadless(1);
		assertNull(world.getBot(5, FLOOR), "срок вышел");
		assertNull(world.getBot(7, FLOOR));
	}

	@Test
	void decayWakesTheOrganicAbove()
	{
		WorldParams p = params();
		p.organicLifetime = 10;
		World world = newWorld(p);
		world.generation = 100;
		Bot bottom = GeneTest.put(world, 5, FLOOR, 0, Bot.LV_ORGANIC_SINK);
		world.runHeadless(5); // нижняя начала отсчёт срока при первом обходе
		Bot top = GeneTest.put(world, 5, FLOOR - 3, 0, Bot.LV_ORGANIC_SINK);
		top.setOrganicSince(world.generation); // как у любой органики, появившейся в ходе игры
		world.runHeadless(5);
		assertEquals(FLOOR - 1, top.getY(), "верхняя легла на нижнюю");
		assertEquals(Bot.LV_ORGANIC_HOLD, top.getAlive());
		world.runHeadless(1); // срок нижней вышел в начале этого поколения: верхняя проснулась и сразу опустилась
		assertNotEquals(bottom, world.getBot(5, FLOOR));
		assertEquals(top, world.getBot(5, FLOOR), "верхняя проснулась и опустилась на дно");
	}

	@Test
	void deadBotBecomesOrganicAndDecays()
	{
		WorldParams p = params();
		p.organicLifetime = 5;
		World world = newWorld(p);
		Bot bot = GeneTest.put(world, 5, FLOOR, 3, Bot.LV_ALIVE); // 3 - 3 за ход = смерть
		world.runHeadless(1);
		assertEquals(Bot.LV_ORGANIC_SINK, bot.getAlive());
		world.runHeadless(4); // умер в поколении 0: срок 5 поколений вышел в начале поколения 5
		assertEquals(bot, world.getBot(5, FLOOR));
		world.runHeadless(1);
		assertNull(world.getBot(5, FLOOR));
	}

	@Test
	void decaySwitchedOnLaterCountsFromThatMoment()
	{
		World world = newWorld(null);
		Bot organic = GeneTest.put(world, 5, FLOOR, 0, Bot.LV_ORGANIC_SINK);
		world.runHeadless(50);
		assertEquals(organic, world.getBot(5, FLOOR));
		WorldParams p = params();
		p.organicLifetime = 20;
		world.setParams(p);
		world.runHeadless(20);
		assertEquals(organic, world.getBot(5, FLOOR));
		world.runHeadless(1);
		assertNull(world.getBot(5, FLOOR));
	}

	@Test
	void decaySwitchedOffKeepsOrganic()
	{
		WorldParams p = params();
		p.organicLifetime = 10;
		World world = newWorld(p);
		Bot organic = GeneTest.put(world, 5, FLOOR, 0, Bot.LV_ORGANIC_SINK);
		world.runHeadless(5);
		world.setParams(params());
		world.runHeadless(100);
		assertEquals(organic, world.getBot(5, FLOOR));
	}

	@Test
	void eatenOrganicLeavesNoGhostInTheDecayQueue()
	{
		WorldParams p = params();
		p.organicLifetime = 10;
		World world = newWorld(p);
		Bot organic = GeneTest.put(world, 5, FLOOR, 0, Bot.LV_ORGANIC_SINK);
		world.runHeadless(2);
		WorldEdits.erase(world, 5, FLOOR);
		Bot newer = GeneTest.put(world, 5, FLOOR, 0, Bot.LV_ORGANIC_SINK); // другая органика на том же месте
		newer.setOrganicSince(world.generation);
		world.runHeadless(9); // срок первой (10) вышел бы, но её уже нет
		assertEquals(newer, world.getBot(5, FLOOR));
		assertNotNull(organic);
	}

	@Test
	void decayDoesNotTouchLivingBots()
	{
		WorldParams p = params();
		p.organicLifetime = 1;
		World world = newWorld(p);
		Bot alive = GeneTest.put(world, 5, 0, 500, Bot.LV_ALIVE);
		world.runHeadless(50);
		assertEquals(alive, world.getBot(5, 0));
	}

	// ---------------------- порядок обхода ----------------------

	/** Два бота едят одну органику с двух сторон: достаётся тому, кто ходит первым. */
	private static Bot[] race(boolean alternate, int startGeneration)
	{
		WorldParams p = params();
		p.scanAlternate = alternate;
		World world = newWorld(p);
		world.generation = startGeneration;
		Bot left = GeneTest.put(world, 4, 50, 500, Bot.LV_ALIVE);
		left.setGene(0, GeneTest.EAT_ABSOLUTE);
		left.setGene(1, 3); // вправо
		Bot right = GeneTest.put(world, 6, 50, 500, Bot.LV_ALIVE);
		right.setGene(0, GeneTest.EAT_ABSOLUTE);
		right.setGene(1, 7); // влево
		GeneTest.put(world, 5, 50, 0, Bot.LV_ORGANIC_HOLD);
		world.runHeadless(1);
		return new Bot[] { left, right };
	}

	@Test
	void defaultScanOrderIsLeftToRightEveryGeneration()
	{
		for (int gen = 0; gen < 4; gen++)
		{
			Bot[] r = race(false, gen);
			assertTrue(r[0].getHealth() > r[1].getHealth(), "поколение " + gen + ": первым ходит левый");
		}
	}

	@Test
	void alternatingScanOrderFlipsEveryOtherGeneration()
	{
		Bot[] even = race(true, 0);
		assertTrue(even[0].getHealth() > even[1].getHealth(), "чётное поколение: слева направо");
		Bot[] odd = race(true, 1);
		assertTrue(odd[1].getHealth() > odd[0].getHealth(), "нечётное поколение: справа налево");
	}

	@Test
	void alternatingScanOrderChangesTheWorldButStaysDeterministic()
	{
		WorldParams p = params();
		p.scanAlternate = true;
		long a = hashWith(p);
		long b = hashWith(p);
		assertEquals(a, b);
		assertNotEquals(WorldHash.of(DeterminismTest.run(DeterminismTest.SEED)), a);
	}

	private static long hashWith(WorldParams p)
	{
		World world = new World(null, DeterminismTest.WIDTH, DeterminismTest.HEIGHT, DeterminismTest.SEED);
		world.setParams(p);
		world.generateAdam();
		world.runHeadless(1500);
		return WorldHash.of(world);
	}

	// ---------------------- запись кадров ----------------------

	/** В кадр записи попадает каждая занятая клетка, в том числе лежащая органика и шагнувшие вниз/вправо (раньше терялись). */
	@Test
	void everyOccupiedCellIsWrittenToTheFrame()
	{
		World world = newWorld(null);
		java.util.List<Integer> written = new java.util.ArrayList<>(); // клетки
		world.recorder = (ru.cyberbiology.test.prototype.record.IRecordManager) java.lang.reflect.Proxy.newProxyInstance(
				getClass().getClassLoader(), new Class<?>[] { ru.cyberbiology.test.prototype.record.IRecordManager.class },
				(proxy, method, args) -> {
					switch (method.getName())
					{
						case "isRecording":
							return true;
						case "writeBot":
							written.add((Integer) args[1]);
							return null;
						default:
							return method.getReturnType() == boolean.class ? (Object) false
									: method.getReturnType() == int.class ? (Object) 0 : null;
					}
				});
		GeneTest.put(world, 2, FLOOR, 0, Bot.LV_ORGANIC_HOLD); // лежит
		GeneTest.put(world, 3, 40, 0, Bot.LV_ORGANIC_SINK); // падает вниз
		Bot walker = GeneTest.put(world, 5, 40, 500, Bot.LV_ALIVE);
		walker.setGene(0, 27); // шаг в абсолютном направлении
		walker.setGene(1, 3); // вправо (по ходу обхода)
		world.runHeadless(1);
		assertEquals(3, written.size(), "записано: " + written.size());
		assertEquals(3, new java.util.HashSet<>(written).size());
		for (int c : written)
			assertFalse(world.cells.isEmpty(c), "записана пустая клетка " + c);
		assertTrue(written.contains(world.cells.index(6, 40)), "шагнувший вправо записан в новой клетке");
	}

	// ---------------------- параметры ----------------------

	@Test
	void newParametersHaveDefaultsAndSurviveSaveAndLoad()
	{
		WorldParams d = WorldParams.defaults();
		assertTrue(d.organicHold);
		assertEquals(0, d.organicLifetime);
		assertTrue(!d.scanAlternate);

		WorldParams p = params();
		p.organicHold = false;
		p.organicLifetime = 777;
		p.scanAlternate = true;
		java.util.Properties props = new java.util.Properties();
		p.store(props);
		WorldParams back = WorldParams.load(props);
		assertTrue(back.sameAs(p));
		assertTrue(!back.organicHold && back.organicLifetime == 777 && back.scanAlternate);
	}
}
