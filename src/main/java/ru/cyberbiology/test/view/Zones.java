package ru.cyberbiology.test.view;

/**
 * Глубинные зоны мира - те же формулы, что в {@code Bot.botEatSun} и {@code Bot.step}.
 * Только для отображения (оверлей зон, подсказка под курсором); правил симуляции не меняет.
 * Если правила поменяются (T9/T10), менять нужно и здесь; тест ZonesTest сверяет эти методы с настоящим ботом.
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

	/** Энергия фотосинтеза в строке y без бонуса за связи многоклеточности: {@code 11 - 15*y/h + t}. Может быть <= 0. */
	public static int sunEnergy(int y, int h, int tier)
	{
		return 11 - (15 * y / h) + tier;
	}

	/**
	 * Первая строка, где фотосинтез уже не дает энергии (sunEnergy <= 0) для яруса минералов {@code tier}.
	 * Может оказаться >= h, тогда света хватает до самого дна.
	 */
	public static int sunZeroRow(int h, int tier)
	{
		// 11 + tier - 15*y/h <= 0  <=>  15*y >= (11 + tier)*h  <=>  y >= ceil((11 + tier)*h / 15)
		return ((11 + tier) * h + 14) / 15;
	}

	/** Сколько минералов в ход получает бот в строке y: 0 - выше середины, 1..3 - глубже (см. {@code Bot.step}). */
	public static int mineralGain(int y, int h)
	{
		// как в Bot.step: +2 и +3 проверяются только внутри условия "глубже середины"
		if (y <= h / 2) return 0;
		int gain = 1;
		if (y > h / 6 * 4) gain++;
		if (y > h / 6 * 5) gain++;
		return gain;
	}

	/** Первая строка, где прирост минералов достигает {@code level} (1..3). */
	public static int mineralRow(int h, int level)
	{
		switch (level)
		{
			case 1: return h / 2 + 1;
			case 2: return Math.max(h / 2, h / 6 * 4) + 1;
			default: return Math.max(h / 2, h / 6 * 5) + 1;
		}
	}
}
