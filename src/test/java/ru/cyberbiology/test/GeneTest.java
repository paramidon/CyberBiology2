package ru.cyberbiology.test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

/**
 * Юнит-тесты правил на маленьких мирах (без окна, один ход через runHeadless).
 *
 * Запуск: {@code gradlew.bat test --tests "*GeneTest*"} (в Linux/macOS: ./gradlew).
 *
 * Мир 11x100: чтобы формулы "энергия солнца = 11 - 15*y/height" считались просто.
 */
class GeneTest
{
	static final int W = 11;
	static final int H = 100;
	static final byte PHOTOSYNTHESIS = 25;
	static final byte EAT_ABSOLUTE = 29;

	static World newWorld()
	{
		return new World(null, W, H, 1);
	}

	/** Бот с геномом из одной команды (остальное - фотосинтез) на заданной клетке. */
	static Bot put(World world, int x, int y, int health, int alive)
	{
		Bot bot = new Bot(world);
		bot.x = x;
		bot.y = y;
		bot.health = health;
		bot.alive = alive;
		bot.direction = 0;
		Arrays.fill(bot.mind, PHOTOSYNTHESIS);
		world.matrix[x][y] = bot;
		return bot;
	}

	// ---------------------- фотосинтез ----------------------

	@Test
	void photosynthesisAtTopGives11MinusUpkeep()
	{
		World world = newWorld();
		Bot bot = put(world, 5, 0, 100, Bot.LV_ALIVE);
		world.runHeadless(1);
		// +11 (11 - 15*0/100), затем -3 за ход
		assertEquals(100 + 11 - 3, bot.health);
		assertEquals(0, bot.mineral); // выше середины минералы не копятся
	}

	@Test
	void photosynthesisDecreasesWithDepth()
	{
		// y = 40: 15*40/100 = 6 -> 11 - 6 = 5
		World world = newWorld();
		Bot shallow = put(world, 2, 0, 100, Bot.LV_ALIVE);
		Bot middle = put(world, 5, 40, 100, Bot.LV_ALIVE);
		world.runHeadless(1);
		assertEquals(100 + 11 - 3, shallow.health);
		assertEquals(100 + 5 - 3, middle.health);
	}

	@Test
	void photosynthesisGivesNothingDeepDown()
	{
		// y = 80: 15*80/100 = 12 -> 11 - 12 < 0, энергии нет, остается только плата за ход
		World world = newWorld();
		Bot deep = put(world, 5, 80, 100, Bot.LV_ALIVE);
		world.runHeadless(1);
		assertEquals(100 - 3, deep.health);
	}

	@Test
	void photosynthesisGetsMineralBonus()
	{
		// minerals >= 100: +1, >= 400: +2 к формуле
		World world = newWorld();
		Bot none = put(world, 1, 0, 100, Bot.LV_ALIVE);
		Bot some = put(world, 5, 0, 100, Bot.LV_ALIVE);
		some.mineral = 100;
		Bot lots = put(world, 9, 0, 100, Bot.LV_ALIVE);
		lots.mineral = 400;
		world.runHeadless(1);
		assertEquals(100 + 11 - 3, none.health);
		assertEquals(100 + 12 - 3, some.health);
		assertEquals(100 + 13 - 3, lots.health);
	}

	@Test
	void mineralsAccumulateBelowHalfOfWorld()
	{
		World world = newWorld();
		Bot top = put(world, 1, 10, 500, Bot.LV_ALIVE);   // выше середины
		Bot mid = put(world, 3, 60, 500, Bot.LV_ALIVE);   // > height/2: +1
		Bot low = put(world, 5, 70, 500, Bot.LV_ALIVE);   // > height/6*4 (=64): +2
		Bot bottom = put(world, 7, 90, 500, Bot.LV_ALIVE); // > height/6*5 (=80): +3
		world.runHeadless(1);
		assertEquals(0, top.mineral);
		assertEquals(1, mid.mineral);
		assertEquals(2, low.mineral);
		assertEquals(3, bottom.mineral);
	}

	// ---------------------- деление ----------------------

	@Test
	void botDividesWhenHealthAbove999()
	{
		World world = newWorld();
		Bot parent = put(world, 5, 0, 1000, Bot.LV_ALIVE);
		world.runHeadless(1);
		// 1000 + 11 (фотосинтез) = 1011 > 999 -> деление: -150, пополам; затем -3 у родителя
		assertEquals((1011 - 150) / 2 - 3, parent.health);
		Bot child = findOther(world, parent);
		assertNotNull(child, "потомок не появился");
		assertEquals(Bot.LV_ALIVE, child.alive);
		assertEquals((1011 - 150) / 2, child.health);
	}

	@Test
	void botDoesNotDivideAtExactly999()
	{
		World world = newWorld();
		// 988 + 11 = 999: порог "больше 999" не пройден
		Bot parent = put(world, 5, 0, 988, Bot.LV_ALIVE);
		world.runHeadless(1);
		assertNull(findOther(world, parent));
		assertEquals(999 - 3, parent.health);
	}

	// ---------------------- смерть ----------------------

	@Test
	void botDiesWhenHealthBelow1()
	{
		World world = newWorld();
		// глубоко: фотосинтез ничего не дает; 3 - 3 = 0 < 1 -> становится органикой
		Bot bot = put(world, 5, 90, 3, Bot.LV_ALIVE);
		world.runHeadless(1);
		assertEquals(0, bot.health);
		assertEquals(Bot.LV_ORGANIC_SINK, bot.alive);
	}

	@Test
	void botSurvivesWithHealth1()
	{
		World world = newWorld();
		Bot bot = put(world, 5, 90, 4, Bot.LV_ALIVE); // 4 - 3 = 1, ровно на границе
		world.runHeadless(1);
		assertEquals(1, bot.health);
		assertEquals(Bot.LV_ALIVE, bot.alive);
	}

	// ---------------------- органика ----------------------

	@Test
	void eatingOrganicGives100() throws Exception
	{
		World world = newWorld();
		Bot bot = put(world, 5, 50, 500, Bot.LV_ALIVE);
		bot.mind[0] = EAT_ABSOLUTE;
		bot.mind[1] = 3; // абсолютное направление 3 = вправо (x+1, тот же y)
		Bot organic = put(world, 6, 50, 0, Bot.LV_ORGANIC_HOLD);
		world.runHeadless(1);
		// -4 за попытку, +100 за органику, -3 за ход
		assertEquals(500 - 4 + 100 - 3, bot.health);
		assertNull(world.matrix[6][50], "органика должна исчезнуть");
		assertSame(bot, world.matrix[5][50]);
		assertTrue(organic.alive != Bot.LV_ALIVE);
	}

	@Test
	void sinkingOrganicFallsToTheFloorAndStops()
	{
		World world = newWorld();
		Bot organic = put(world, 5, 90, 0, Bot.LV_ORGANIC_SINK);
		world.runHeadless(20);
		assertEquals(H - 1, organic.y);
		assertSame(organic, world.matrix[5][H - 1]);
	}

	// ---------------------- родство ----------------------

	@Test
	void isRelativeAllowsAtMostOneDifferingGene()
	{
		World world = newWorld();
		Bot a = new Bot(world);
		Bot b = new Bot(world);
		assertEquals(1, a.isRelative(a, b), "одинаковые геномы");
		b.mind[17] = 5;
		assertEquals(1, a.isRelative(a, b), "1 отличие - еще родня");
		b.mind[63] = 7;
		assertEquals(0, a.isRelative(a, b), "2 отличия - уже не родня");
		// отличия в одном 8-байтном блоке и в разных блоках считаются одинаково
		Bot c = new Bot(world);
		c.mind[0] = 1;
		c.mind[1] = 1;
		assertEquals(0, a.isRelative(a, c));
		Bot d = new Bot(world);
		d.mind[0] = 1;
		d.mind[8] = 1;
		assertEquals(0, a.isRelative(a, d));
	}

	@Test
	void isRelativeIsFalseForNonLivingBot()
	{
		World world = newWorld();
		Bot a = new Bot(world);
		Bot organic = new Bot(world);
		organic.alive = Bot.LV_ORGANIC_SINK;
		assertEquals(0, a.isRelative(a, organic));
	}

	// ---------------------- исправления T7 (World.fixedRules = true / false) ----------------------

    static final byte LOOK_ABSOLUTE = 31;
    static final byte GENE_ATTACK = 49;

    static World newWorld(boolean fixedRules)
    {
        World world = newWorld();
        world.fixedRules = fixedRules;
        return world;
    }

    /** Бот смотрит вправо командой 31; адрес перехода 10 в mind[2]; остальные команды - 63 (не назначена). */
    static Bot lookRightGenome(World world)
    {
        Bot bot = put(world, 5, 50, 500, Bot.LV_ALIVE);
        Arrays.fill(bot.mind, (byte) 63);
        bot.mind[0] = LOOK_ABSOLUTE;
        bot.mind[1] = 3; // абсолютное направление 3 = вправо (x+1)
        bot.mind[2] = 10;
        return bot;
    }

    @Test
    void lookAbsoluteIsRegisteredWithFixedRules()
    {
        World world = newWorld(true);
        Bot bot = lookRightGenome(world);
        world.runHeadless(1);
        // справа пусто (2): адрес прыгает на mind[2] = 10; команда 63 не назначена: адрес + 63 -> 9
        assertEquals(9, bot.adr);
    }

    @Test
    void lookAbsoluteIsJustAJumpWithOldRules()
    {
        World world = newWorld(false);
        Bot bot = lookRightGenome(world);
        world.runHeadless(1);
        // без обработчика команда 31 - безусловный переход на 31
        assertEquals(31, bot.adr);
    }

    /** Атакующий и сосед "перед" ним (относительное направление 0 - клетка слева-сверху), геном атакующего - атака 49. */
    static Bot[] attackPair(World world)
    {
        Bot attacker = put(world, 5, 50, 500, Bot.LV_ALIVE);
        Bot victim = put(world, 4, 49, 500, Bot.LV_ALIVE);
        attacker.mind[0] = GENE_ATTACK;
        return new Bot[] {attacker, victim};
    }

    @Test
    void geneAttackChangesVictimGenomeWithFixedRules()
    {
        World world = newWorld(true);
        Bot[] pair = attackPair(world);
        Bot attacker = pair[0];
        Bot victim = pair[1];
        byte[] before = victim.mind.clone();
        world.runHeadless(1);
        assertFalse(Arrays.equals(before, victim.mind), "геном соседа должен измениться");
        assertEquals(1, attacker.adr); // атака завершает ход, адрес +1
    }

    @Test
    void geneAttackIsJustAJumpWithOldRules()
    {
        World world = newWorld(false);
        Bot[] pair = attackPair(world);
        Bot attacker = pair[0];
        Bot victim = pair[1];
        byte[] before = victim.mind.clone();
        world.runHeadless(1);
        assertArrayEquals(before, victim.mind);
        assertEquals(GENE_ATTACK, attacker.adr); // безусловный переход на 49
    }

    @Test
    void goGreenIsCappedAt255WithFixedRules()
    {
        World world = newWorld(true);
        Bot bot = new Bot(world);
        bot.goGreen(bot, 200);
        assertEquals(200, bot.c_green, "200 < 255: без ограничения");
        bot.goGreen(bot, 100);
        assertEquals(255, bot.c_green, "300 -> 255");
    }

    @Test
    void goGreenCapsEarlyWithOldRules()
    {
        World world = newWorld(false);
        Bot bot = new Bot(world);
        bot.goGreen(bot, 200);
        // старая проверка "c_green + num > 255" срабатывала уже при 200 + 200
        assertEquals(255, bot.c_green);
    }

    /** Атакующий ест соседа справа (здоровье 50); возвращает соседа. */
    static Bot eatRightVictim(World world, int attackerHealth, int attackerMineral, int victimMineral)
    {
        Bot attacker = put(world, 5, 50, attackerHealth, Bot.LV_ALIVE);
        attacker.mineral = attackerMineral;
        attacker.mind[0] = EAT_ABSOLUTE;
        attacker.mind[1] = 3; // вправо
        Bot victim = put(world, 6, 50, 50, Bot.LV_ALIVE);
        victim.mineral = victimMineral;
        return victim;
    }

    @Test
    void eatDoesNotLeaveNegativeHealthWithFixedRules()
    {
        World world = newWorld(true);
        // здоровье 2 - плата 4 -> 0, а не -2; поэтому жертве не достается лишних минералов
        Bot victim = eatRightVictim(world, 2, 0, 100);
        world.runHeadless(1);
        assertEquals(100, victim.mineral);
    }

    @Test
    void eatWithNegativeHealthGivesVictimExtraMineralsWithOldRules()
    {
        World world = newWorld(false);
        Bot victim = eatRightVictim(world, 2, 0, 100);
        world.runHeadless(1);
        // старое: 100 - (-2 / 2) = 101
        assertEquals(101, victim.mineral);
    }

    @Test
    void fightLeavesVictimMineralsReducedOnceOnBothRules()
    {
        // минералы: атакующий 10, жертва 100 -> жертва 90 после боя; здоровье 20 - 4 = 16 -> 90 - 16 / 2 = 82
        for (boolean fixed : new boolean[] {true, false})
        {
            World world = newWorld(fixed);
            Bot victim = eatRightVictim(world, 20, 10, 100);
            world.runHeadless(1);
            assertEquals(82, victim.mineral, "fixedRules = " + fixed);
        }
    }

    /** Любой другой бот в мире, кроме заданного. */
	private static Bot findOther(World world, Bot except)
	{
		for (Bot[] column : world.matrix)
			for (Bot b : column)
				if (b != null && b != except)
					return b;
		return null;
	}
}
