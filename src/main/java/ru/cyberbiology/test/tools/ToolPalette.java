package ru.cyberbiology.test.tools;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Supplier;

import javax.swing.Box;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JToggleButton;
import javax.swing.JToolBar;
import javax.swing.SwingUtilities;

import ru.cyberbiology.test.Bot;
import ru.cyberbiology.test.World;
import ru.cyberbiology.test.tools.Brush.Cell;

/**
 * Палитра инструментов редактирования (T6): вторая строка панели инструментов (инструмент, кисть, набор генома,
 * буфер), мышь на карте и вкладка «Осмотр» справа. Все изменения мира идут через {@code world.enqueue(...)}
 * (см. {@link Tools}), поэтому работают и на паузе, и на любой скорости.
 *
 * Подключение из главного окна - один вызов {@link #install}, плюс {@link #paintOverlay(Graphics)} в paint карты
 * и {@link #onFrame(World)} в paint окна (поток мира).
 *
 * T12 (редактор генома, {@link GenomeEditor}): кнопка «Редактировать геном» в панели осмотра правит живого бота
 * через очередь правок мира, кнопка «Править буфер» в панели инструментов - геном для инструмента «Бот».
 * Точки расширения: {@link #getBuffer()}, {@link #addPreset(GenomePreset)} (свои наборы в списке «Геном»), {@link #getInspector()}.
 * Класс используется только из EDT, кроме {@link #onFrame(World)}.
 */
public final class ToolPalette implements ToolContext
{
	private final JPanel mapPanel;
	private final Supplier<World> existingWorld;
	private final Supplier<World> ensureWorld;
	private final JTabbedPane sideTabs;

	private final GenomeBuffer buffer = new GenomeBuffer();
	private final GenomePreset bufferPreset = buffer.asPreset();
	private final InspectPanel inspector = new InspectPanel();

	private final List<Tool> tools = Tools.all();
	private Tool tool = Tools.INSPECT;
	private Brush brush = new Brush(1, Brush.Shape.SQUARE);

	private final JToolBar toolBar = new JToolBar();
	private final JComboBox<GenomePreset> presetBox = new JComboBox<>();
	private final JLabel bufferLabel = new JLabel();
	private final JLabel hintLabel = new JLabel();

	/** Клетка под курсором (для следа кисти), -1 - курсор вне карты */
	private int hoverX = -1;
	private int hoverY = -1;
	/** Предыдущая клетка при протягивании; нужна, чтобы при быстром движении мыши не оставалось дыр */
	private int lastX = -1;
	private int lastY = -1;
	private boolean dragging;

	private ToolPalette(JPanel mapPanel, Supplier<World> existingWorld, Supplier<World> ensureWorld, JTabbedPane sideTabs)
	{
		this.mapPanel = mapPanel;
		this.existingWorld = existingWorld;
		this.ensureWorld = ensureWorld;
		this.sideTabs = sideTabs;
		buildToolBar();
		sideTabs.addTab("Осмотр", inspector);
		inspector.setEditHandler(this::editSelectedBot);
		MouseAdapter mouse = new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				onPress(e);
			}

			@Override
			public void mouseDragged(MouseEvent e)
			{
				onDrag(e);
			}

			@Override
			public void mouseReleased(MouseEvent e)
			{
				dragging = false;
			}

			@Override
			public void mouseMoved(MouseEvent e)
			{
				setHover(cellX(e), cellY(e));
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				setHover(-1, -1);
			}
		};
		mapPanel.addMouseListener(mouse);
		mapPanel.addMouseMotionListener(mouse);
	}

	/**
	 * Подключает палитру к окну: вторая строка под панелью скорости (в NORTH остается панель скорости,
	 * поверх нее кладется общая панель из двух строк), вкладка «Осмотр» в {@code sideTabs}.
	 *
	 * @param content       корень окна с {@code BorderLayout} и панелью инструментов в NORTH
	 * @param mapPanel      панель карты (на ней ловится мышь)
	 * @param sideTabs      правая панель с вкладками (легенда), сюда добавляется «Осмотр»
	 * @param existingWorld текущий мир или {@code null}, если его еще нет (для рисования следа кисти)
	 * @param ensureWorld   то же, но создает мир, если его нет (на нажатие мыши)
	 */
	public static ToolPalette install(Container content, JPanel mapPanel, JTabbedPane sideTabs,
		Supplier<World> existingWorld, Supplier<World> ensureWorld)
	{
		ToolPalette palette = new ToolPalette(mapPanel, existingWorld, ensureWorld, sideTabs);
		BorderLayout layout = (BorderLayout) content.getLayout();
		Component north = layout.getLayoutComponent(BorderLayout.NORTH);
		JPanel stack = new JPanel(new GridLayout(0, 1));
		if (north != null)
		{
			content.remove(north);
			stack.add(north);
		}
		stack.add(palette.toolBar);
		content.add(stack, BorderLayout.NORTH);
		return palette;
	}

	// ====================== доступ для расширений ======================

	public GenomeBuffer getBuffer()
	{
		return buffer;
	}

	public InspectPanel getInspector()
	{
		return inspector;
	}

	/** Добавляет набор в список «Геном» (перед «Из буфера») */
	public void addPreset(GenomePreset preset)
	{
		presetBox.insertItemAt(preset, presetBox.getItemCount() - 1);
	}

	/** Вызывать в потоке мира на каждом кадре: обновляет панель осмотра */
	public void onFrame(World world)
	{
		inspector.onFrame(world);
	}

	// ====================== панель ======================

	private void buildToolBar()
	{
		toolBar.setFloatable(false);
		toolBar.add(new JLabel(" Инструмент: "));
		ButtonGroup toolGroup = new ButtonGroup();
		for (Tool t : tools)
		{
			JToggleButton button = new JToggleButton(t.getName(), t == tool);
			button.setFocusable(false); // чтобы Space оставался паузой
			button.setToolTipText(t.getTooltip());
			button.addActionListener(e -> selectTool(t));
			toolGroup.add(button);
			toolBar.add(button);
		}

		toolBar.addSeparator();
		toolBar.add(new JLabel(" Кисть: "));
		ButtonGroup sizeGroup = new ButtonGroup();
		for (int size : Brush.SIZES)
		{
			JToggleButton button = new JToggleButton(String.valueOf(size), size == brush.size());
			button.setFocusable(false);
			button.setToolTipText("Размер кисти " + size + " × " + size + " клеток");
			button.addActionListener(e -> brush = new Brush(size, brush.shape()));
			sizeGroup.add(button);
			toolBar.add(button);
		}
		JComboBox<Brush.Shape> shapeBox = new JComboBox<>(Brush.Shape.values());
		shapeBox.setFocusable(false);
		shapeBox.setToolTipText("Форма кисти");
		shapeBox.setMaximumSize(new Dimension(100, 26));
		shapeBox.addActionListener(e -> brush = new Brush(brush.size(), (Brush.Shape) shapeBox.getSelectedItem()));
		toolBar.add(shapeBox);

		toolBar.addSeparator();
		toolBar.add(new JLabel(" Геном: "));
		for (GenomePreset preset : GenomePresets.builtIn())
			presetBox.addItem(preset);
		presetBox.addItem(bufferPreset);
		presetBox.setFocusable(false);
		presetBox.setToolTipText("Геном для инструмента «Бот»");
		presetBox.setMaximumSize(new Dimension(130, 26));
		toolBar.add(presetBox);

		bufferLabel.setToolTipText("Буфер генома: заполняется инструментом «Копировать геном»");
		buffer.addListener(this::updateBufferLabel);
		updateBufferLabel();
		toolBar.add(bufferLabel);
		JButton editBuffer = new JButton("Править буфер");
		editBuffer.setFocusable(false);
		editBuffer.setToolTipText("Открыть редактор генома для буфера (пустой буфер начинается с «Адама»)");
		editBuffer.addActionListener(e -> editBuffer());
		toolBar.add(editBuffer);

		toolBar.add(Box.createHorizontalGlue());
		hintLabel.setForeground(new Color(150, 40, 40));
		toolBar.add(hintLabel);
	}

	// ====================== редактор генома (T12) ======================

	/** Кнопка «Редактировать геном» в панели осмотра: правит живого бота, которого показывает осмотр. */
	private void editSelectedBot()
	{
		World world = existingWorld.get();
		if (world == null)
			return;
		// бота и его геном читаем в потоке мира, окно открываем в EDT
		world.enqueueRead(w ->
		{
			Bot bot = inspector.trackedLiveBot();
			if (bot == null)
			{
				SwingUtilities.invokeLater(() -> hint("Выберите живого бота инструментом «Осмотр»"));
				return;
			}
			byte[] genome = bot.getMind();
			String name = "бот (" + bot.getX() + ", " + bot.getY() + ")";
			SwingUtilities.invokeLater(() ->
			{
				hint("");
				GenomeEditor.open(SwingUtilities.getWindowAncestor(mapPanel), new GenomeEditor.Target(
					"Редактор генома: " + name, genome, "Применить к боту",
					(g, report) -> world.enqueue(w2 ->
						report.accept(WorldEdits.setGenome(w2, bot, g) ? "Геном применен к боту."
							: "Бот уже исчез (съеден, стерт или умер): геном не применен.")),
					(g, report) -> setBufferFromEditor(g, report)));
			});
		});
	}

	/** Кнопка «Править буфер»: геном буфера (или «Адам», если он пуст) */
	private void editBuffer()
	{
		byte[] genome = buffer.isEmpty() ? GenomePresets.adam() : buffer.get();
		GenomeEditor.open(SwingUtilities.getWindowAncestor(mapPanel), new GenomeEditor.Target(
			"Редактор генома: буфер", genome, "Применить в буфер", (g, report) -> setBufferFromEditor(g, report), null));
	}

	private void setBufferFromEditor(byte[] genome, java.util.function.Consumer<String> report)
	{
		SwingUtilities.invokeLater(() ->
		{
			buffer.set(genome, "редактор");
			usePreset(bufferPreset);
			report.accept("Геном в буфере. Инструмент «Бот» с набором «Из буфера» поставит ботов с ним.");
		});
	}

	private void updateBufferLabel()
	{
		bufferLabel.setText(buffer.isEmpty() ? "  Буфер: пуст" : "  Буфер: " + buffer.getSource());
	}

	private void selectTool(Tool newTool)
	{
		tool = newTool;
		hint("");
		mapPanel.repaint();
	}

	// ====================== ToolContext ======================

	@Override
	public World world()
	{
		return ensureWorld.get();
	}

	@Override
	public GenomeBuffer buffer()
	{
		return buffer;
	}

	@Override
	public GenomePreset preset()
	{
		return (GenomePreset) presetBox.getSelectedItem();
	}

	@Override
	public GenomePreset bufferPreset()
	{
		return bufferPreset;
	}

	@Override
	public void usePreset(GenomePreset preset)
	{
		presetBox.setSelectedItem(preset);
	}

	@Override
	public InspectPanel inspector()
	{
		return inspector;
	}

	@Override
	public void showInspector()
	{
		sideTabs.setSelectedComponent(inspector);
	}

	@Override
	public void hint(String text)
	{
		hintLabel.setText(text + " ");
	}

	// ====================== мышь ======================

	private static int cellX(MouseEvent e)
	{
		return Math.floorDiv(e.getX(), World.cellSize());
	}

	private static int cellY(MouseEvent e)
	{
		return Math.floorDiv(e.getY(), World.cellSize());
	}

	private void onPress(MouseEvent e)
	{
		if (!SwingUtilities.isLeftMouseButton(e))
			return;
		int cx = cellX(e), cy = cellY(e);
		World world = ensureWorld.get();
		dragging = true;
		lastX = cx;
		lastY = cy;
		apply(world, cx, cy, cx, cy);
	}

	private void onDrag(MouseEvent e)
	{
		int cx = cellX(e), cy = cellY(e);
		setHover(cx, cy);
		if (!dragging)
			return;
		World world = existingWorld.get();
		if (world == null)
			return;
		apply(world, lastX, lastY, cx, cy);
		lastX = cx;
		lastY = cy;
	}

	/** Применяет инструмент по отрезку между двумя клетками мыши (при щелчке - одна клетка) */
	private void apply(World world, int x0, int y0, int x1, int y1)
	{
		List<Cell> cells = tool.usesBrush()
			? brush.stroke(x0, y0, x1, y1, world.width, world.height)
			: (WorldEdits.inside(world, x1, y1) ? List.of(new Cell(x1, y1)) : List.of());
		if (!cells.isEmpty())
			tool.apply(this, cells);
	}

	private void setHover(int cx, int cy)
	{
		if (cx == hoverX && cy == hoverY)
			return;
		repaintBrush(hoverX, hoverY);
		hoverX = cx;
		hoverY = cy;
		repaintBrush(hoverX, hoverY);
	}

	private void repaintBrush(int cx, int cy)
	{
		if (cx < 0 && cy < 0)
			return;
		int half = brush.size() / 2 + 1;
		mapPanel.repaint((cx - half) * World.cellSize(), (cy - half) * World.cellSize(), (2 * half + 1) * World.cellSize(), (2 * half + 1) * World.cellSize());
	}

	// ====================== рисование поверх карты ======================

	/** Рисует поверх карты след кисти и рамку выбранной в осмотре клетки; вызывать из paint панели карты (EDT). */
	public void paintOverlay(Graphics g0)
	{
		World world = existingWorld.get();
		if (world == null)
			return;
		Graphics2D g = (Graphics2D) g0.create();
		try
		{
			Color preview = tool.getPreviewColor();
			if (preview != null && tool.usesBrush() && hoverX >= 0)
			{
				g.setColor(new Color(preview.getRed(), preview.getGreen(), preview.getBlue(), 110));
				for (Cell c : brush.cells(hoverX, hoverY, world.width, world.height))
					g.fillRect(c.x() * World.cellSize(), c.y() * World.cellSize(), World.cellSize(), World.cellSize());
			}
			int[] marked = inspector.markedCell();
			if (marked != null && marked[0] < world.width && marked[1] < world.height)
			{
				g.setColor(new Color(255, 190, 0));
				g.setStroke(new BasicStroke(2f));
				g.drawRect(marked[0] * World.cellSize() - 2, marked[1] * World.cellSize() - 2, World.cellSize() + 3, World.cellSize() + 3);
			}
		} finally
		{
			g.dispose();
		}
	}
}
