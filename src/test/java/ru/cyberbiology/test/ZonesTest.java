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
 * проверяем на живом боте в каждой строке миров разной высоты.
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

	/** Бот с одним фотосинтезом в клетке (1, y); возвращает изменение здоровья и минералов за один ход. */
	private static int[] oneTurn(int height, int y, int mineral)
	{
		World world = new World(null, 3, height, 1);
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
		return new int[] {bot.health - 500 + 3, bot.mineral - mineral}; // +3: плата за ход
	}

	@Test
	void sunZoneMatchesPhotosynthesis()
	{
		for (int h : HEIGHTS)
			for (int y = 0; y < h; y++)
				for (int i = 0; i < TIER_MINERALS.length; i++)
				{
					int tier = TIER_OF[i];
					int real = oneTurn(h, y, TIER_MINERALS[i])[0];
					assertEquals(Math.max(Zones.sunEnergy(y, h, tier), 0), real, "h=" + h + " y=" + y + " min=" + TIER_MINERALS[i]);
					// граница: до sunZeroRow энергия есть, с неё - нет
					assertEquals(y < Zones.sunZeroRow(h, tier), real > 0, "граница h=" + h + " y=" + y + " tier=" + tier);
				}
	}

	@Test
	void mineralZonesMatchStep()
	{
		for (int h : HEIGHTS)
			for (int y = 0; y < h; y++)
			{
				int gain = oneTurn(h, y, 0)[1];
				assertEquals(Zones.mineralGain(y, h), gain, "h=" + h + " y=" + y);
				for (int level = 1; level <= 3; level++)
					assertEquals(gain >= level, y >= Zones.mineralRow(h, level), "граница h=" + h + " y=" + y + " level=" + level);
			}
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
