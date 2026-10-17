package ru.cyberbiology.test.view;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;

import javax.swing.JPanel;

import ru.cyberbiology.test.Bot;
import ru.cyberbiology.test.World;
import ru.cyberbiology.test.prototype.view.IView;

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
	 * Цвет живого бота (RGB)
	 */
	protected abstract int aliveColor(Bot bot);

	/**
	 * Базовый цвет бота: зависит от его цвета, энергии и минералов
	 */
	protected static int botColor(Bot bot)
	{
		int green = bot.c_green - ((bot.c_green * bot.health) / 2000);
		int blue = (int) (bot.c_blue * 0.8 - ((bot.c_blue * bot.mineral) / 2000));
		return rgb(bot.c_red, green, blue);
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
		int fw = Math.min(world.width * World.BOTW + 2, w);
		int fh = Math.min(world.height * World.BOTH + 2, h);
		fillRect(px, w, h, 0, 0, fw, fh, BLACK);

		int population = 0;
		int organic = 0;
		Bot[][] matrix = world.matrix;
		for (int x = 0; x < world.width; x++)
		{
			Bot[] column = matrix[x];
			int px0 = x * World.BOTW;
			for (int y = 0; y < world.height; y++)
			{
				Bot bot = column[y];
				int py0 = y * World.BOTH;
				if (bot == null)
				{
					fillRect(px, w, h, px0, py0, World.BOTW, World.BOTH, WHITE);
				} else if (bot.alive == 1 || bot.alive == 2)
				{
					fillRect(px, w, h, px0, py0, World.BOTW, World.BOTH, ORGANIC);
					organic++;
				} else if (bot.alive == 3)
				{
					// черная обводка слева/сверху, внутри цвет бота
					fillRect(px, w, h, px0, py0, World.BOTW, World.BOTH, BLACK);
					fillRect(px, w, h, px0 + 1, py0 + 1, World.BOTW - 1, World.BOTH - 1, aliveColor(bot));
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
