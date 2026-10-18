package ru.cyberbiology.test.view;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;

import ru.cyberbiology.test.World;
import ru.cyberbiology.test.WorldParams;
import ru.cyberbiology.test.prototype.view.IView;
import ru.cyberbiology.test.prototype.view.LegendEntry;

/**
 * Панель легенды: что означает цвет клетки в текущем виде и что показывают линии зон.
 * Строки берутся у вида ({@link IView#getLegend()}), поэтому при смене вида вызывается {@link #setView(IView)}.
 * Только EDT.
 */
public class LegendPanel extends JPanel
{
	/** Во сколько раз образец крупнее настоящей клетки */
	private static final int SCALE = 5;
	/** Ширина текста в CSS-пикселях HTML-метки; Swing масштабирует ее примерно в 1,3 раза, итого ~195 px */
	private static final int TEXT_WIDTH = 150;
	private static final int PANEL_WIDTH = 290;

	private final JPanel content = new JPanel();

	public LegendPanel()
	{
		super(new BorderLayout());
		content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
		content.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
		JScrollPane scroll = new JScrollPane(content,
			ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		scroll.setBorder(BorderFactory.createEmptyBorder());
		scroll.getVerticalScrollBar().setUnitIncrement(16);
		add(scroll, BorderLayout.CENTER);
		setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, Color.GRAY));
		setPreferredSize(new Dimension(PANEL_WIDTH, 100));
	}

	private IView view;
	/** Параметры мира, по которым написаны тексты зон */
	private WorldParams params = WorldParams.defaults();

	/** Перестраивает легенду под вид (null - только зоны). */
	public void setView(IView view)
	{
		this.view = view;
		rebuild();
	}

	/**
	 * Параметры мира для текстов зон (вызывается на каждом кадре; перестраивает легенду, только если параметры
	 * другие: объект параметров мира не меняется на месте, поэтому достаточно сравнить ссылки и значения).
	 */
	public void setParams(WorldParams p)
	{
		if (p == null || p == params || p.sameAs(params))
		{
			if (p != null)
				params = p;
			return;
		}
		params = p;
		rebuild();
	}

	private void rebuild()
	{
		content.removeAll();
		if (view != null)
		{
			content.add(header("Легенда<br>Вид: " + escape(view.getName())));
			for (LegendEntry entry : view.getLegend())
				content.add(entryRow(entry));
		}
		content.add(Box.createVerticalStrut(8));
		content.add(header("Зоны карты<br>(кнопка «Зоны»)"));
		for (JComponent row : zoneRows(params))
			content.add(row);
		content.add(Box.createVerticalGlue());
		content.revalidate();
		content.repaint();
	}

	private static JLabel header(String text)
	{
		JLabel label = new JLabel("<html>" + text + "</html>");
		label.setFont(label.getFont().deriveFont(Font.BOLD, 13f));
		label.setBorder(BorderFactory.createEmptyBorder(2, 0, 6, 0));
		label.setAlignmentX(LEFT_ALIGNMENT);
		return label;
	}

	private static JComponent entryRow(LegendEntry entry)
	{
		return row(entry.hasSample() ? new CellSample(entry.rgb(), entry.outlined()) : new Spacer(),
			entry.title(), entry.description());
	}

	/** Описание зон по параметрам мира; цвета линий те же, что рисует {@link MapOverlay}. */
	static List<JComponent> zoneRows(WorldParams p)
	{
		String minerals = zoneMineralText(p);
		return List.of(
			row(new LineSample(Zones.SUN_RGB, false), "Граница света",
				"Ниже сплошной линии фотосинтез не даёт энергии. Энергия фотосинтеза = " + p.sunBase + " − "
				+ p.sunSlope + "·y/высота (y — номер строки сверху), без минералов. "
				+ "Дальше от поверхности света всё меньше."
				+ (p.seasons ? " Сезоны включены: линии показывают средний уровень солнца." : "")),
			row(new LineSample(Zones.SUN_RGB, true), "Свет глубже при минералах",
				"Пунктиры: при минералах ≥ 100 (+1) и ≥ 400 (+2) граница света уходит ниже. "
				+ "Звенья многоклеточных получают ещё +4 за каждую связь, поэтому светят глубже."),
			row(new LineSample(Zones.MINERAL_RGB, false), "Накопление минералов", minerals));
	}

	/** Текст о зонах минералов по параметрам (числа те же, что в Bot.step). */
	static String zoneMineralText(WorldParams p)
	{
		if (p.mineralGain <= 0)
			return "Минералы не копятся (прирост за ход = 0).";
		int g = p.mineralGain;
		return "Глубже " + p.mineralBand1Num + "/" + p.mineralBand1Den + " высоты бот копит минералы: +" + g
			+ " в ход, глубже " + p.mineralBand2Num + "/" + p.mineralBand2Den + " — ещё +" + g
			+ ", глубже " + p.mineralBand3Num + "/" + p.mineralBand3Den + " — ещё +" + g
			+ " (2-я и 3-я зоны действуют только внутри 1-й). Максимум " + p.mineralCap + ".";
	}

	private static JComponent row(JComponent sample, String title, String description)
	{
		JPanel row = new JPanel(new BorderLayout(8, 0));
		row.setAlignmentX(LEFT_ALIGNMENT);
		row.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));

		JPanel left = new JPanel(new BorderLayout());
		left.setOpaque(false);
		left.setPreferredSize(new Dimension(SCALE * World.cellSize() + 6, 10));
		left.add(sample, BorderLayout.NORTH);
		row.add(left, BorderLayout.WEST);

		JLabel text = new JLabel("<html><body style='width:" + TEXT_WIDTH + "px'><b>" + escape(title)
			+ "</b><br>" + escape(description) + "</body></html>");
		text.setVerticalAlignment(JLabel.TOP);
		row.add(text, BorderLayout.CENTER);

		// в BoxLayout строка не должна растягиваться по высоте
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
		return row;
	}

	private static String escape(String s)
	{
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	/** Пустое место вместо образца (строка-пояснение) */
	private static class Spacer extends JComponent
	{
		Spacer()
		{
			setPreferredSize(new Dimension(1, 1));
		}
	}

	/** Образец клетки: рисуется как в AbstractView.paint, но в SCALE раз крупнее (+ серая рамка, чтобы белое было видно). */
	private static class CellSample extends JComponent
	{
		private final int rgb;
		private final boolean outlined;

		CellSample(int rgb, boolean outlined)
		{
			this.rgb = rgb;
			this.outlined = outlined;
			setPreferredSize(new Dimension(SCALE * World.cellSize() + 2, SCALE * World.cellSize() + 2));
		}

		@Override
		protected void paintComponent(Graphics g)
		{
			int w = SCALE * World.cellSize();
			int h = SCALE * World.cellSize();
			if (outlined)
			{
				// как в рендерере: черный квадрат, внутри (без верхней и левой полоски) цвет бота
				g.setColor(Color.BLACK);
				g.fillRect(1, 1, w, h);
				g.setColor(new Color(rgb));
				g.fillRect(1 + SCALE, 1 + SCALE, w - SCALE, h - SCALE);
			} else
			{
				g.setColor(new Color(rgb));
				g.fillRect(1, 1, w, h);
			}
			g.setColor(Color.GRAY);
			g.drawRect(0, 0, w + 1, h + 1);
		}
	}

	/** Образец линии зоны */
	private static class LineSample extends JComponent
	{
		private final Color color;
		private final boolean dashed;

		LineSample(int rgb, boolean dashed)
		{
			this.color = new Color(rgb);
			this.dashed = dashed;
			setPreferredSize(new Dimension(SCALE * World.cellSize() + 2, 10));
		}

		@Override
		protected void paintComponent(Graphics g0)
		{
			Graphics2D g = (Graphics2D) g0.create();
			g.setColor(color);
			g.setStroke(dashed
				? new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[] {5f, 3f}, 0f)
				: new BasicStroke(2f));
			g.drawLine(0, 5, getWidth(), 5);
			g.dispose();
		}
	}
}
