package ru.cyberbiology.test.view;

import java.awt.Color;
import java.util.List;

import ru.cyberbiology.test.Cells;
import ru.cyberbiology.test.stats.GenomeHash;

/**
 * Раскраска по родословной: цвет живого бота зависит только от хеша его генома.
 * Клоны (одинаковый геном) выглядят одинаково, поэтому разросшаяся линия видна как цветное пятно.
 * Бот с мутацией получает новый, не похожий на родителя цвет: так сразу видно, где появился новый геном.
 */
public class ViewLineage extends AbstractView
{
	/** Строка цветовой подсказки: образец цвета (RGB) и описание. */
	public record ColorKeyEntry(int rgb, String description)
	{
	}

	@Override
	public String getName()
	{
		return "Родословная (цвет по геному)";
	}

	@Override
	protected int aliveColor(Cells cells, int c)
	{
		return colorOf(GenomeHash.of(cells.mind, c * Cells.MIND_SIZE, Cells.MIND_SIZE));
	}

	/** Цвет по хешу генома: оттенок из хеша, насыщенность и яркость в пределах, где цвет не сливается с фоном и органикой. */
	public static int colorOf(long hash)
	{
		float hue = ((hash >>> 8) & 0xFFFF) / 65536f;
		float saturation = 0.6f + 0.4f * ((hash >>> 24) & 0xFF) / 255f;
		float brightness = 0.55f + 0.4f * ((hash >>> 32) & 0xFF) / 255f;
		return Color.HSBtoRGB(hue, saturation, brightness) & 0xFFFFFF;
	}

	/**
	 * Описание цветов этого отрисовщика простыми данными (для легенды).
	 * TODO(после слияния T4): заменить на {@code IView.getLegend()} / {@code LegendEntry}
	 * и удалить этот метод вместе с {@link ColorKeyEntry}.
	 */
	public List<ColorKeyEntry> getLegendDescription()
	{
		return List.of(new ColorKeyEntry(WHITE, "Пустая клетка"),
				new ColorKeyEntry(ORGANIC, "Органика (мертвый бот)"),
				new ColorKeyEntry(colorOf(1), "Живой бот: цвет задается хешем генома, у клонов цвет одинаковый"),
				new ColorKeyEntry(colorOf(0x7FL << 32 | 0x55L << 24 | 0x2000L), "Другой геном - другой цвет; мутант не похож на родителя"));
	}
}
