package ru.cyberbiology.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import ru.cyberbiology.test.prototype.view.LegendEntry;
import ru.cyberbiology.test.view.ViewBasic;
import ru.cyberbiology.test.view.ViewMultiCell;
import ru.cyberbiology.test.view.Zones;

/**
 * Зоны оверлея (Zones) должны совпадать с настоящими формулами Bot.botEatSun и Bot.step:
 * проверяем на живом боте в каждой строке миров разной высоты, с параметрами по умолчанию
 * и с измененными параметрами мира (солнце, зоны и прирост минералов).
 *
 * Запуск: {@code gradlew.bat test --tests "*ZonesTest*"} (в Linux/macOS: ./gradlew).
 */
class ZonesTest
{
	static final byte PHOTOSYNTHESIS = 25;
	static final int[] HEIGHTS = {1, 2, 5, 6, 7, 12, 13, 15, 16, 31, 50, 99, 100, 120, 250};
	/** Минералы бота в начале хода для ярусов бонуса 0, 1, 2 */
	static final int[] TIER_MINERALS = {0, 99, 100, 399, 400, 999};
	static final int[] TIER_OF = {0, 0, 1, 1, 2, 2};

	/** Наборы параметров: умолчания и несколько измененных (в т.ч. 2-я зона выше 1-й и солнце без ослабления). */
	static List<WorldParams> paramSets()
	{
		WorldParams a = WorldParams.defaults();
		a.sunBase = 20;
		a.sunSlope = 30;
		a.mineralBand1Num = 1;
		a.mineralBand1Den = 3;
		a.mineralBand2Num = 1;
		a.mineralBand2Den = 2;
		a.mineralBand3Num = 3;
		a.mineralBand3Den = 4;
		a.mineralGain = 2;

		WorldParams b = WorldParams.defaults();
		b.sunBase = 5;
		b.sunSlope = 7;
		b.mineralBand1Num = 2;
		b.mineralBand1Den = 3;
		b.mineralBand2Num = 1;
		b.mineralBand2Den = 4; // выше 1-й зоны: действует сразу вместе с ней
		b.mineralBand3Num = 9;
		b.mineralBand3Den = 10;
		b.mineralGain = 3;
		b.stepCost = 1;

		WorldParams c = WorldParams.defaults();
		c.sunSlope = 0; // света хватает до дна
		c.mineralGain = 0; // минералы не копятся

		return List.of(WorldParams.defaults(), a.clamp(), b.clamp(), c.clamp());
	}

	/** Бот с одним фотосинтезом в клетке (1, y); возвращает изменение здоровья и минералов за один ход. */
	private static int[] oneTurn(int height, int y, int mineral, WorldParams p)
	{
		World world = new World(null, 3, height, 1);
		world.setParams(p);
		Bot bot = new Bot(world);
		bot.x = 1;
		bot.y = y;
		bot.health = 500;
		bot.mineral = mineral;
		bot.alive = Bot.LV_ALIVE;
		bot.direction = 0;
		Arrays.fill(bot.mind, PHOTOSYNTHESIS);
		world.matrix[1][y] = bot;
		world.runHeadless(1);
		assertEquals(Bot.LV_ALIVE, bot.alive);
		return new int[] {bot.health - 500 + p.stepCost, bot.mineral - mineral}; // + плата за ход
	}

	@Test
	void sunZoneMatchesPhotosynthesis()
	{
		for (WorldParams p : paramSets())
			for (int h : HEIGHTS)
				for (int y = 0; y < h; y++)
					for (int i = 0; i < TIER_MINERALS.length; i++)
					{
						int tier = TIER_OF[i];
						int real = oneTurn(h, y, TIER_MINERALS[i], p)[0];
						String where = p + " h=" + h + " y=" + y + " min=" + TIER_MINERALS[i];
						assertEquals(Math.max(Zones.sunEnergy(y, h, tier, p), 0), real, where);
						// граница: до sunZeroRow энергия есть, с неё - нет
						assertEquals(y < Zones.sunZeroRow(h, tier, p), real > 0, "граница " + where);
					}
	}

	@Test
	void mineralZonesMatchStep()
	{
		for (WorldParams p : paramSets())
			for (int h : HEIGHTS)
				for (int y = 0; y < h; y++)
				{
					int gain = oneTurn(h, y, 0, p)[1];
					String where = p + " h=" + h + " y=" + y;
					assertEquals(Zones.mineralGain(y, h, p), gain, where);
					int level = Zones.mineralLevel(y, h, p);
					assertEquals(level * p.mineralGain, gain, where);
					for (int l = 1; l <= Zones.MINERAL_LEVELS; l++)
						assertEquals(level >= l, y >= Zones.mineralRow(h, l, p), "граница " + where + " level=" + l);
				}
	}

	@Test
	void changedParamsMoveTheZones()
	{
		// при умолчаниях граница света (без минералов) на 11/15 высоты, минералы - глубже середины
		WorldParams d = WorldParams.defaults();
		assertEquals(Math.ceilDiv(11 * 150, 15), Zones.sunZeroRow(150, 0, d));
		assertEquals(150 / 2 + 1, Zones.mineralRow(150, 1, d));
		WorldParams a = paramSets().get(1);
		assertEquals(Math.ceilDiv(20 * 150, 30), Zones.sunZeroRow(150, 0, a));
		assertEquals(150 / 3 + 1, Zones.mineralRow(150, 1, a));
		WorldParams c = paramSets().get(3);
		assertEquals(150, Zones.sunZeroRow(150, 0, c), "без ослабления света хватает до дна");
		assertEquals(0, Zones.mineralGain(149, 150, c));
	}

	@Test
	void viewsDescribeThemselves()
	{
		List<LegendEntry> basic = new ViewBasic().getLegend();
		List<LegendEntry> multi = new ViewMultiCell().getLegend();
		assertTrue(basic.stream().anyMatch(e -> e.rgb() == 0xFFFFFF && !e.outlined()), "пустая клетка");
		assertTrue(basic.stream().anyMatch(e -> e.rgb() == 0xC8C8C8), "органика");
		assertTrue(basic.stream().noneMatch(e -> e.rgb() == 0xFF00FF), "в базовом виде нет пурпурного");
		assertTrue(multi.stream().anyMatch(e -> e.rgb() == 0xFF00FF && e.outlined()), "многоклеточный");
		assertTrue(multi.size() > basic.size() - 6, "у вида с цепочками своя легенда");
		// образец красного хищника рисуется по той же формуле, что и бот (health = 0 -> цвет без затемнения)
		assertTrue(basic.stream().anyMatch(e -> e.rgb() == 0xFF0000 && e.outlined()));
	}
}
