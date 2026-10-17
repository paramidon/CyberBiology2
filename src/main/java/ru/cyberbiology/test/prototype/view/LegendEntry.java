package ru.cyberbiology.test.prototype.view;

/**
 * Одна строка легенды: образец клетки и короткое описание.
 * Образец рисуется так же, как отрисовщик рисует клетку (см. AbstractView.paint), только крупнее.
 *
 * @param rgb         цвет заливки образца (0xRRGGBB); {@link #NO_SAMPLE} - строка без образца (просто пояснение)
 * @param outlined    true - живой бот: черная обводка слева/сверху и цвет внутри; false - клетка залита целиком
 * @param title       заголовок строки
 * @param description пояснение (обычный текст, без HTML)
 */
public record LegendEntry(int rgb, boolean outlined, String title, String description)
{
	/** Значение rgb для строки без образца */
	public static final int NO_SAMPLE = -1;

	/** Клетка, залитая целиком (пустая, органика) */
	public static LegendEntry cell(int rgb, String title, String description)
	{
		return new LegendEntry(rgb, false, title, description);
	}

	/** Живой бот: черная обводка и цвет внутри */
	public static LegendEntry bot(int rgb, String title, String description)
	{
		return new LegendEntry(rgb, true, title, description);
	}

	/** Пояснение без образца */
	public static LegendEntry note(String title, String description)
	{
		return new LegendEntry(NO_SAMPLE, false, title, description);
	}

	public boolean hasSample()
	{
		return rgb != NO_SAMPLE;
	}
}
