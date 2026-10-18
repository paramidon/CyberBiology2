package ru.cyberbiology.test.view;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.Supplier;

import javax.swing.JLabel;
import javax.swing.JPanel;

import ru.cyberbiology.test.World;
import ru.cyberbiology.test.WorldParams;

/**
 * Наложение на карту, рисуется поверх готового буфера в paint панели (не в симуляции):
 * линии зон (свет и минералы) и рамка вокруг клетки под курсором.
 * Всё состояние читается и меняется только в EDT.
 */
public class MapOverlay extends MouseAdapter
{

	private static final Color HOVER = new Color(0, 190, 255);
	private static final Font LABEL_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 11);

	private final JPanel panel;
	private final Supplier<World> worldSource;
	private final JLabel hoverLabel;

	private boolean zonesVisible;
	/** Параметры мира для зон: снимаются в кадре потоком мира и передаются сюда через {@link #setParams} */
	private WorldParams params = WorldParams.defaults();
	private int hoverX = -1;
	private int hoverY = -1;

	/**
	 * @param panel       панель карты (на ней же и рисуем, и ловим мышь)
	 * @param worldSource текущий мир (может вернуть null)
	 * @param hoverLabel  метка для координат клетки под курсором (в панели инструментов)
	 */
	public MapOverlay(JPanel panel, Supplier<World> worldSource, JLabel hoverLabel)
	{
		this.panel = panel;
		this.worldSource = worldSource;
		this.hoverLabel = hoverLabel;
		panel.addMouseListener(this);
		panel.addMouseMotionListener(this);
	}

	public boolean isZonesVisible()
	{
		return zonesVisible;
	}

	public void setZonesVisible(boolean visible)
	{
		zonesVisible = visible;
		panel.repaint();
	}

	/**
	 * Параметры мира, по которым считаются зоны (объект мира не меняется на месте, см. {@code World.setParams}).
	 * Вызывать в EDT; при смене параметров обновляются линии и подсказка под курсором.
	 */
	public void setParams(WorldParams p)
	{
		if (p == null || p == params)
			return;
		params = p;
		if (hoverX >= 0)
		{
			int x = hoverX, y = hoverY;
			hoverX = -1; // заставить updateHover перестроить текст
			updateHover(x, y);
		}
		if (zonesVisible)
			panel.repaint();
	}

	// ---------------------- мышь ----------------------

	@Override
	public void mouseMoved(MouseEvent e)
	{
		updateHover(e.getX() / World.cellSize(), e.getY() / World.cellSize());
	}

	@Override
	public void mouseDragged(MouseEvent e)
	{
		mouseMoved(e);
	}

	@Override
	public void mouseExited(MouseEvent e)
	{
		updateHover(-1, -1);
	}

	private void updateHover(int cx, int cy)
	{
		World world = worldSource.get();
		if (world == null || cx < 0 || cy < 0 || cx >= world.width || cy >= world.height)
		{
			cx = -1;
			cy = -1;
		}
		if (cx == hoverX && cy == hoverY)
			return;
		repaintCell(hoverX, hoverY);
		hoverX = cx;
		hoverY = cy;
		repaintCell(hoverX, hoverY);
		if (cx < 0)
		{
			hoverLabel.setText("");
		} else
		{
			int h = world.height;
			int sun = Math.max(Zones.sunEnergy(cy, h, 0, params), 0);
			hoverLabel.setText(String.format(" Клетка: %d, %d  солнце %d  минералы +%d/ход",
				cx, cy, sun, Zones.mineralGain(cy, h, params)));
		}
	}

	private void repaintCell(int cx, int cy)
	{
		if (cx >= 0)
			panel.repaint(cx * World.cellSize() - 2, cy * World.cellSize() - 2, World.cellSize() + 4, World.cellSize() + 4);
	}

	// ---------------------- рисование ----------------------

	/** Рисует наложение поверх карты; вызывать из paint панели после вывода буфера. */
	public void paint(Graphics g0)
	{
		World world = worldSource.get();
		if (world == null)
			return;
		Graphics2D g = (Graphics2D) g0.create();
		try
		{
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			if (zonesVisible)
				paintZones(g, world);
			if (hoverX >= 0 && hoverX < world.width && hoverY < world.height)
			{
				g.setColor(HOVER);
				g.setStroke(new BasicStroke(1f));
				g.drawRect(hoverX * World.cellSize() - 1, hoverY * World.cellSize() - 1, World.cellSize() + 1, World.cellSize() + 1);
			}
		} finally
		{
			g.dispose();
		}
	}

	private void paintZones(Graphics2D g, World world)
	{
		int h = world.height;
		int right = world.width * World.cellSize();
		g.setFont(LABEL_FONT);
		FontMetrics fm = g.getFontMetrics();

		Color sun = new Color(Zones.SUN_RGB);
		for (int tier = 0; tier < Zones.SUN_TIERS; tier++)
		{
			int row = Zones.sunZeroRow(h, tier, params);
			if (row >= h) continue; // света хватает до самого дна
			if (tier > 0 && row == Zones.sunZeroRow(h, tier - 1, params)) continue; // совпала с предыдущей линией
			String text = tier == 0 ? "Свет кончается (минералов < 100)"
				: tier == 1 ? "Свет кончается (минералов ≥ 100)" : "Свет кончается (минералов ≥ 400)";
			hLine(g, row * World.cellSize(), right, sun, tier > 0);
			label(g, fm, text, 4, row * World.cellSize() - 3, sun, false, right);
		}
		if (params.mineralGain <= 0)
			return; // минералы не копятся - линий нет
		Color mineral = new Color(Zones.MINERAL_RGB);
		for (int level = 1; level <= Zones.MINERAL_LEVELS; level++)
		{
			int row = Zones.mineralRow(h, level, params);
			if (row >= h) continue;
			hLine(g, row * World.cellSize(), right, mineral, level > 1);
			label(g, fm, "Минералы +" + level * params.mineralGain + "/ход", 0, row * World.cellSize() - 3, mineral, true, right);
		}
	}

	/** Тонкая полупрозрачная горизонтальная линия на границе строк (между строкой y/World.cellSize()-1 и y/World.cellSize()) */
	private static void hLine(Graphics2D g, int y, int right, Color color, boolean dashed)
	{
		g.setComposite(AlphaComposite.SrcOver);
		g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 190));
		g.setStroke(dashed
			? new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[] {6f, 4f}, 0f)
			: new BasicStroke(1f));
		g.drawLine(0, y, right, y);
	}

	/** Подпись над линией: на светлой полупрозрачной подложке, слева или прижатая вправо к краю мира. */
	private static void label(Graphics2D g, FontMetrics fm, String text, int x, int baseline, Color color,
		boolean alignRight, int right)
	{
		int tw = fm.stringWidth(text);
		int lx = alignRight ? Math.max(right - tw - 6, 0) : x;
		Rectangle box = new Rectangle(lx - 2, baseline - fm.getAscent(), tw + 4, fm.getHeight());
		g.setColor(new Color(255, 255, 255, 170));
		g.fillRect(box.x, box.y, box.width, box.height);
		g.setColor(color.darker());
		g.drawString(text, lx, baseline);
	}
}
