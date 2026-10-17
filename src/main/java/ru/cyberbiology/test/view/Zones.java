package ru.cyberbiology.test.view;

import ru.cyberbiology.test.WorldParams;

/**
 * Глубинные зоны мира - те же формулы, что в {@code Bot.botEatSun} и {@code Bot.step}, с параметрами мира
 * ({@link WorldParams}: солнце {@code sunBase}/{@code sunSlope}, зоны минералов {@code mineralBand*}, прирост
 * {@code mineralGain}). Только для отображения (оверлей зон, подсказка под курсором, легенда); правил симуляции не меняет.
 * Сезоны (T10) не учитываются: это средняя картина ({@code sunScale = 1}).
 * Если правила поменяются, менять нужно и здесь; тест ZonesTest сверяет эти методы с настоящим ботом.
 *
 * Строки считаются от 0 сверху, {@code h} - высота мира в клетках.
 */
public final class Zones
{
	/** Цвет линий света (RGB) */
	public static final int SUN_RGB = 0xFF8C00;
	/** Цвет линий минералов (RGB) */
	public static final int MINERAL_RGB = 0x1E5AFF;

	private Zones() {}

	/**
	 * Ярус бонуса к фотосинтезу по минералам бота: 0 - меньше 100, 1 - от 100, 2 - от 400
	 * (в {@code botEatSun} это переменная {@code t}).
	 */
	public static final int SUN_TIERS = 3;

	/** Число зон минералов (в каждой следующей прирост больше на {@code mineralGain}) */
	public static final int MINERAL_LEVELS = 3;

	/**
	 * Энергия фотосинтеза в строке y без бонуса за связи многоклеточности:
	 * {@code sunBase - sunSlope*y/h + t}. Может быть <= 0.
	 */
	public static int sunEnergy(int y, int h, int tier, WorldParams p)
	{
		return p.sunBase - (p.sunSlope * y / h) + tier;
	}

	/**
	 * Первая строка, где фотосинтез уже не дает энергии (sunEnergy <= 0) для яруса минералов {@code tier}.
	 * Равна h, если света хватает до самого дна.
	 */
	public static int sunZeroRow(int h, int tier, WorldParams p)
	{
		for (int y = 0; y < h; y++)
			if (sunEnergy(y, h, tier, p) <= 0)
				return y;
		return h;
	}

	/**
	 * Сколько зон минералов действует в строке y (0..3), как в {@code Bot.step}:
	 * 2-я и 3-я зоны проверяются только внутри 1-й.
	 */
	public static int mineralLevel(int y, int h, WorldParams p)
	{
		if (y <= h / p.mineralBand1Den * p.mineralBand1Num) return 0;
		int level = 1;
		if (y > h / p.mineralBand2Den * p.mineralBand2Num) level++;
		if (y > h / p.mineralBand3Den * p.mineralBand3Num) level++;
		return level;
	}

	/** Сколько минералов в ход получает бот в строке y (без учета предела {@code mineralCap}). */
	public static int mineralGain(int y, int h, WorldParams p)
	{
		return mineralLevel(y, h, p) * p.mineralGain;
	}

	/** Первая строка, где действует не меньше {@code level} (1..3) зон минералов; h - такой строки нет. */
	public static int mineralRow(int h, int level, WorldParams p)
	{
		for (int y = 0; y < h; y++)
			if (mineralLevel(y, h, p) >= level)
				return y;
		return h;
	}
}
