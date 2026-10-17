package ru.cyberbiology.test.stats;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.util.List;
import java.util.function.ToDoubleFunction;

import javax.swing.JComponent;

/** Простой линейный график на Java2D: несколько рядов по оси поколений, сетка, подписи осей, легенда. */
public class LineChart extends JComponent
{
	/** Ряд графика: подпись, цвет и функция получения значения из точки статистики. */
	public record Series(String name, Color color, ToDoubleFunction<StatsSample> value)
	{
	}

	private static final int MARGIN_LEFT = 58;
	private static final int MARGIN_RIGHT = 12;
	private static final int MARGIN_TOP = 34;
	private static final int MARGIN_BOTTOM = 24;

	private final String title;
	private final List<Series> series;
	/** true - значения в долях 0..1, ось подписывается в процентах и фиксируется на 0..100% */
	private final boolean percent;
	private volatile StatsSample[] samples = new StatsSample[0];

	public LineChart(String title, boolean percent, List<Series> series)
	{
		this.title = title;
		this.percent = percent;
		this.series = List.copyOf(series);
		setOpaque(true);
		setBackground(Color.WHITE);
		setForeground(new Color(0x303030));
	}

	/** Задает данные (EDT) и перерисовывает. */
	public void setSamples(StatsSample[] samples)
	{
		this.samples = samples;
		repaint();
	}

	@Override
	protected void paintComponent(Graphics g0)
	{
		Graphics2D g = (Graphics2D) g0.create();
		try
		{
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			g.setColor(getBackground());
			g.fillRect(0, 0, getWidth(), getHeight());
			paintChart(g, samples);
		} finally
		{
			g.dispose();
		}
	}

	private void paintChart(Graphics2D g, StatsSample[] data)
	{
		FontMetrics fm = g.getFontMetrics();
		g.setColor(getForeground());
		g.drawString(title, MARGIN_LEFT, fm.getAscent() + 4);

		int plotX = MARGIN_LEFT;
		int plotY = MARGIN_TOP;
		int plotW = getWidth() - MARGIN_LEFT - MARGIN_RIGHT;
		int plotH = getHeight() - MARGIN_TOP - MARGIN_BOTTOM;
		if (plotW < 20 || plotH < 20)
			return;

		// легенда справа от заголовка
		int lx = MARGIN_LEFT + fm.stringWidth(title) + 24;
		for (Series s : series)
		{
			g.setColor(s.color());
			g.fillRect(lx, fm.getAscent() - 4 + 4, 10, 4);
			g.setColor(getForeground());
			g.drawString(s.name(), lx + 14, fm.getAscent() + 4);
			lx += 14 + fm.stringWidth(s.name()) + 16;
		}

		double max = percent ? 1.0 : niceMax(maxValue(data));
		int firstGen = data.length == 0 ? 0 : data[0].generation();
		int lastGen = data.length == 0 ? 1 : data[data.length - 1].generation();
		if (lastGen <= firstGen)
			lastGen = firstGen + 1;

		// сетка и подписи оси Y
		int ticks = 4;
		for (int i = 0; i <= ticks; i++)
		{
			double v = max * i / ticks;
			int y = plotY + plotH - (int) Math.round((double) plotH * i / ticks);
			g.setColor(new Color(0xE3E3E3));
			g.drawLine(plotX, y, plotX + plotW, y);
			g.setColor(getForeground());
			String label = percent ? Math.round(v * 100) + "%" : formatNumber(v);
			g.drawString(label, plotX - 6 - fm.stringWidth(label), y + fm.getAscent() / 2 - 1);
		}
		// подписи оси X (поколения)
		String left = String.valueOf(firstGen);
		String right = String.valueOf(lastGen);
		g.setColor(getForeground());
		g.drawString(left, plotX, plotY + plotH + fm.getAscent() + 4);
		g.drawString(right, plotX + plotW - fm.stringWidth(right), plotY + plotH + fm.getAscent() + 4);
		String axis = "поколение";
		g.drawString(axis, plotX + (plotW - fm.stringWidth(axis)) / 2, plotY + plotH + fm.getAscent() + 4);
		g.setColor(new Color(0x9A9A9A));
		g.drawRect(plotX, plotY, plotW, plotH);

		if (data.length == 0)
		{
			g.setColor(new Color(0x808080));
			String text = "нет данных";
			g.drawString(text, plotX + (plotW - fm.stringWidth(text)) / 2, plotY + plotH / 2);
			return;
		}

		g.setClip(plotX, plotY - 2, plotW + 1, plotH + 4);
		g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (Series s : series)
		{
			Path2D path = new Path2D.Double();
			for (int i = 0; i < data.length; i++)
			{
				double x = plotX + plotW * (double) (data[i].generation() - firstGen) / (lastGen - firstGen);
				double v = Math.max(0, Math.min(max, s.value().applyAsDouble(data[i])));
				double y = plotY + plotH - plotH * v / max;
				if (i == 0)
					path.moveTo(x, y);
				else
					path.lineTo(x, y);
			}
			g.setColor(s.color());
			g.draw(path);
			if (data.length == 1)
			{ // одна точка линии не образует - рисуем кружок
				double v = Math.max(0, Math.min(max, s.value().applyAsDouble(data[0])));
				g.fillOval(plotX - 2, (int) (plotY + plotH - plotH * v / max) - 2, 5, 5);
			}
		}
	}

	private double maxValue(StatsSample[] data)
	{
		double max = 0;
		for (StatsSample d : data)
			for (Series s : series)
				max = Math.max(max, s.value().applyAsDouble(d));
		return max;
	}

	/** Округляет вверх до «красивого» числа 1, 2, 5 × 10^k (минимум 1), чтобы подписи оси были ровными. */
	static double niceMax(double v)
	{
		if (!(v > 1))
			return 1;
		double exp = Math.pow(10, Math.floor(Math.log10(v)));
		double f = v / exp;
		double nice = f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10;
		return nice * exp;
	}

	static String formatNumber(double v)
	{
		if (v >= 1_000_000)
			return trim(v / 1_000_000) + "M";
		if (v >= 10_000)
			return trim(v / 1000) + "k";
		return trim(v);
	}

	private static String trim(double v)
	{
		return v == Math.rint(v) ? String.valueOf((long) v) : String.format(java.util.Locale.ROOT, "%.1f", v);
	}
}
