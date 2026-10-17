package ru.cyberbiology.test.tools;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Кисть: размер (нечетный, в клетках) и форма. Чистая геометрия, без мира и без Swing.
 * Клетки за пределами мира отбрасываются (мир по горизонтали замкнут для ботов, но кисть через край не переходит).
 */
public record Brush(int size, Shape shape)
{
	/** Размеры кисти в клетках */
	public static final int[] SIZES = {1, 3, 5, 9};

	/** Клетка мира */
	public record Cell(int x, int y)
	{
	}

	/** Форма кисти. «Круг» при размере 3 дает крест из 5 клеток. */
	public enum Shape
	{
		SQUARE("Квадрат"),
		CIRCLE("Круг");

		private final String title;

		Shape(String title)
		{
			this.title = title;
		}

		@Override
		public String toString()
		{
			return title;
		}
	}

	public Brush
	{
		if (size < 1 || size % 2 == 0)
			throw new IllegalArgumentException("Размер кисти должен быть нечетным и положительным: " + size);
		if (shape == null)
			throw new IllegalArgumentException("shape == null");
	}

	/** Входит ли клетка со смещением (dx, dy) от центра в кисть */
	public boolean covers(int dx, int dy)
	{
		int half = size / 2;
		if (shape == Shape.SQUARE)
			return Math.abs(dx) <= half && Math.abs(dy) <= half;
		return dx * dx + dy * dy <= half * half;
	}

	/** Клетки кисти с центром в (cx, cy), только внутри мира width x height; порядок: по строкам сверху вниз */
	public List<Cell> cells(int cx, int cy, int width, int height)
	{
		List<Cell> result = new ArrayList<>();
		addCells(result, cx, cy, width, height);
		return result;
	}

	/** Клетки, закрашенные кистью при протягивании от (x0, y0) до (x1, y1) (без повторов). */
	public List<Cell> stroke(int x0, int y0, int x1, int y1, int width, int height)
	{
		Set<Cell> unique = new LinkedHashSet<>();
		for (Cell c : line(x0, y0, x1, y1))
			unique.addAll(cells(c.x(), c.y(), width, height));
		return new ArrayList<>(unique);
	}

	private void addCells(List<Cell> out, int cx, int cy, int width, int height)
	{
		int half = size / 2;
		for (int y = cy - half; y <= cy + half; y++)
		{
			if (y < 0 || y >= height)
				continue;
			for (int x = cx - half; x <= cx + half; x++)
			{
				if (x < 0 || x >= width)
					continue;
				if (covers(x - cx, y - cy))
					out.add(new Cell(x, y));
			}
		}
	}

	/** Клетки отрезка (Брезенхэм), оба конца включены; нужен, чтобы при быстром движении мыши не оставалось дыр. */
	public static List<Cell> line(int x0, int y0, int x1, int y1)
	{
		List<Cell> result = new ArrayList<>();
		int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
		int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
		int err = dx - dy;
		int x = x0, y = y0;
		while (true)
		{
			result.add(new Cell(x, y));
			if (x == x1 && y == y1)
				break;
			int e2 = 2 * err;
			if (e2 > -dy)
			{
				err -= dy;
				x += sx;
			}
			if (e2 < dx)
			{
				err += dx;
				y += sy;
			}
		}
		return result;
	}
}
