package ru.cyberbiology.test.view;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.List;

import javax.swing.JPanel;

import ru.cyberbiology.test.Bot;
import ru.cyberbiology.test.Cells;
import ru.cyberbiology.test.World;
import ru.cyberbiology.test.prototype.view.IView;
import ru.cyberbiology.test.prototype.view.LegendEntry;

/**
 * Базовый отрисовщик.
 * Пишет пиксели напрямую в массив переиспользуемого буфера вместо сотен тысяч
 * вызовов fillRect/drawRect и создания нового изображения на каждый кадр.
 * Буферов два: пока окно выводит один, рисуем в другой.
 */
public abstract class AbstractView implements IView
{
	protected static final int WHITE	= 0xFFFFFF;
	protected static final int BLACK	= 0x000000;
	protected static final int ORGANIC	= 0xC8C8C8;
	protected static final int MAGENTA	= 0xFF00FF;

	private final BufferedImage[] buffers = new BufferedImage[2];
	private int current;

	/**
	 * Цвет живого бота в клетке c (RGB)
	 */
	protected abstract int aliveColor(Cells cells, int c);

	/**
	 * Базовый цвет бота: зависит от его цвета, энергии и минералов
	 */
	protected static int botColor(Cells s, int c)
	{
		return botColor(s.red[c], s.green[c], s.blue[c], s.health[c], s.mineral[c]);
	}

	/** Та же формула по отдельным числам: ее же использует легенда для образцов. */
	public static int botColor(int cRed, int cGreen, int cBlue, int health, int mineral)
	{
		int green = cGreen - ((cGreen * health) / 2000);
		int blue = (int) (cBlue * 0.8 - ((cBlue * mineral) / 2000));
		return rgb(cRed, green, blue);
	}

	/** Строки легенды, общие для всех видов: пустая клетка и органика. */
	protected static List<LegendEntry> commonLegend()
	{
		return List.of(
			LegendEntry.cell(WHITE, "Пустая клетка", "Свободное место."),
			LegendEntry.cell(ORGANIC, "Органика",
				"Мёртвый бот. Тонет вниз, пока не упрётся в дно или в другую клетку. "
				+ "Боты могут её съесть: +100 энергии."));
	}

	/** Строки легенды про цвет обычного (одноклеточного) бота: красный, зелёный, синий и их затемнение. */
	protected static List<LegendEntry> botColorLegend()
	{
		return List.of(
			LegendEntry.bot(botColor(255, 0, 0, 0, 0), "Хищник (красный)",
				"Чем краснее бот, тем больше он питается другими ботами и органикой."),
			LegendEntry.bot(botColor(0, 170, 0, 0, 0), "Фотосинтез (зелёный)",
				"Чем зеленее бот, тем больше энергии он берёт у Солнца. Голодный бот светлее."),
			LegendEntry.bot(botColor(0, 170, 0, 999, 0), "Фотосинтез, сытый (тёмно-зелёный)",
				"Зелёный темнеет по мере накопления энергии: G − G·здоровье/2000."),
			LegendEntry.bot(botColor(0, 0, 170, 0, 0), "Минералы (синий)",
				"Чем синее бот, тем больше он превращает минералы в энергию."),
			LegendEntry.bot(botColor(0, 0, 170, 0, 999), "Минералы, много запасов (тёмно-синий)",
				"Синий темнеет по мере накопления минералов: 0,8·B − B·минералы/2000."),
			LegendEntry.note("Смешанные цвета", "Смесь цветов означает смешанную стратегию питания. "
				+ "Чёрная линия слева и сверху — обводка клетки живого бота."));
	}

	protected static int rgb(int r, int g, int b)
	{
		return (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
	}

	private static int clamp(int c)
	{
		return c < 0 ? 0 : (c > 255 ? 255 : c);
	}

	@Override
	public synchronized Image paint(World world, JPanel canvas)// окно может рисовать из разных потоков (поток мира/плеера и EDT)
	{
		int w = Math.max(canvas.getWidth(), 1);
		int h = Math.max(canvas.getHeight(), 1);

		current ^= 1;
		BufferedImage img = buffers[current];
		if (img == null || img.getWidth() != w || img.getHeight() != h)
		{
			img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
			buffers[current] = img;
		}
		int[] px = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
		Arrays.fill(px, canvas.getBackground().getRGB() & 0xFFFFFF);

		// рамка вокруг мира
		int fw = Math.min(world.width * World.cellSize() + 2, w);
		int fh = Math.min(world.height * World.cellSize() + 2, h);
		fillRect(px, w, h, 0, 0, fw, fh, BLACK);

		int population = 0;
		int organic = 0;
		final Cells cells = world.cells;
		final byte[] alive = cells.alive;
		final int cs = World.cellSize();
		final boolean border = cs >= 3;// при 2 px рамки нет, иначе цвет бота почти не виден
		for (int y = 0, c = 0; y < cells.height; y++)
		{
			int py0 = y * cs;
			for (int x = 0; x < cells.width; x++, c++)
			{
				int px0 = x * cs;
				int a = alive[c];
				if (a == 0)
				{
					fillRect(px, w, h, px0, py0, cs, cs, WHITE);
				} else if (a == Bot.LV_ORGANIC_HOLD || a == Bot.LV_ORGANIC_SINK)
				{
					fillRect(px, w, h, px0, py0, cs, cs, ORGANIC);
					organic++;
				} else if (a == Bot.LV_ALIVE)
				{
					// черная обводка слева/сверху, внутри цвет бота
					if (border)
					{
						fillRect(px, w, h, px0, py0, cs, cs, BLACK);
						fillRect(px, w, h, px0 + 1, py0 + 1, cs - 1, cs - 1, aliveColor(cells, c));
					} else
						fillRect(px, w, h, px0, py0, cs, cs, aliveColor(cells, c));
					population++;
				}
			}
		}
		world.population = population;
		world.organic = organic;
		return img;
	}

	private static void fillRect(int[] px, int w, int h, int x0, int y0, int rw, int rh, int color)
	{
		int x1 = Math.min(x0 + rw, w);
		int y1 = Math.min(y0 + rh, h);
		if (x0 >= x1)
			return;
		for (int y = y0; y < y1; y++)
		{
			int row = y * w;
			for (int i = row + x0, end = row + x1; i < end; i++)
				px[i] = color;
		}
	}
}
