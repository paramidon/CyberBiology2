package ru.cyberbiology.test.tools;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.MouseEvent;
import java.util.Arrays;

import javax.swing.AbstractListModel;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListSelectionModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;

import ru.cyberbiology.test.Bot;
import ru.cyberbiology.test.World;

/**
 * Панель осмотра: данные выбранного бота и расшифрованный геном с подсвеченной текущей командой (adr).
 *
 * Выбор запоминает самого бота, а не клетку: панель следует за ним, пока он жив и в мире
 * (органика тоже тонет и остается тем же объектом). Если объект пропал (съеден, стерт, мир заменен),
 * панель пишет об этом. Выбранная пустая клетка перечитывается, пока в ней не появится объект.
 *
 * Потоки: {@link #select}/{@link #clear} вызываются в EDT и ставят чтение в очередь мира;
 * {@link #onFrame} вызывается потоком мира из {@code MainWindow.paint()} на каждом кадре и обновляет данные
 * (на паузе после каждой перерисовки тоже). Поля {@code tracked/cellX/cellY/lost} трогает только поток мира.
 */
public final class InspectPanel extends JPanel
{
	// ---- состояние потока мира ----
	private Bot tracked;
	private int cellX = -1;
	private int cellY = -1;
	private boolean lost;

	// ---- состояние EDT ----
	private final JTextArea summary = new JTextArea(8, 20);
	private final JLabel swatch = new JLabel();
	private final GenomeModel model = new GenomeModel();
	/** Длинные описания команд в узкую панель не влезают: полный текст строки - в подсказке */
	private final JList<String> list = new JList<>(model)
	{
		@Override
		public String getToolTipText(MouseEvent e)
		{
			int index = locationToIndex(e.getPoint());
			return index < 0 || index >= model.getSize() ? null : model.getElementAt(index).substring(2);
		}
	};
	private final JButton editButton = new JButton("Редактировать геном");
	private Runnable editHandler;
	private int shownAdr = -1;
	private int shownX = -1;
	private int shownY = -1;

	/** Клетка, которую показывает панель, для рамки на карте; -1 - ничего не выбрано. Читается из EDT. */
	private volatile int markX = -1;
	private volatile int markY = -1;

	public InspectPanel()
	{
		super(new BorderLayout());
		setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

		summary.setEditable(false);
		summary.setLineWrap(true);
		summary.setWrapStyleWord(true);
		summary.setFocusable(false);
		summary.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
		summary.setOpaque(false);
		summary.setText("Выберите инструмент «Осмотр»\nи щелкните по клетке карты.");

		swatch.setOpaque(true);
		swatch.setPreferredSize(new Dimension(28, 28));
		swatch.setBorder(BorderFactory.createLineBorder(Color.GRAY));
		swatch.setVisible(false);
		JPanel swatchBox = new JPanel(new BorderLayout());
		swatchBox.setOpaque(false);
		swatchBox.add(swatch, BorderLayout.NORTH);

		JPanel top = new JPanel(new BorderLayout());
		top.setOpaque(false);
		top.add(summary, BorderLayout.CENTER);
		top.add(swatchBox, BorderLayout.EAST);
		add(top, BorderLayout.NORTH);

		list.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
		list.setSelectionModel(new NoSelection());
		list.setFocusable(false);
		list.setCellRenderer(new RowRenderer());
		JScrollPane scroll = new JScrollPane(list);
		scroll.setBorder(BorderFactory.createTitledBorder("Геном (► - текущая команда)"));
		add(scroll, BorderLayout.CENTER);

		editButton.setEnabled(false);
		editButton.setFocusable(false);
		editButton.setToolTipText("Открыть редактор генома выбранного живого бота; изменения идут в мир через очередь правок");
		editButton.addActionListener(e ->
		{
			if (editHandler != null)
				editHandler.run();
		});
		add(editButton, BorderLayout.SOUTH);
		setPreferredSize(new Dimension(280, 100));
	}

	/** Клетка, выбранная в осмотре, для рамки на карте; {@code null} - ничего не выбрано */
	public int[] markedCell()
	{
		return markX < 0 ? null : new int[] {markX, markY};
	}

	/** Что делает кнопка «Редактировать геном» (EDT); ставит {@link ToolPalette} */
	public void setEditHandler(Runnable handler)
	{
		editHandler = handler;
	}

	/** Выбранный живой бот или {@code null}. Только для потока мира. */
	Bot trackedLiveBot()
	{
		return tracked != null && tracked.isAlive() ? tracked : null;
	}

	// ====================== вызывается в EDT ======================

	/** Выбрать клетку (x, y): панель начнет показывать то, что там лежит, и следить за этим объектом. */
	public void select(World world, int x, int y)
	{
		world.enqueueRead(w ->
		{
			cellX = x;
			cellY = y;
			lost = false;
			tracked = WorldEdits.inside(w, x, y) ? w.getBot(x, y) : null;
			publish(w);
		});
	}

	/** Снять выбор */
	public void clear(World world)
	{
		world.enqueueRead(w ->
		{
			tracked = null;
			cellX = -1;
			cellY = -1;
			lost = false;
			publish(w);
		});
	}

	// ====================== вызывается в потоке мира ======================

	/** Обновить показанные данные; вызывать из {@code MainWindow.paint()} (поток мира, между поколениями). */
	public void onFrame(World world)
	{
		if (cellX < 0)
			return;
		if (tracked != null)
		{
			int c = tracked.cell(); // бот мог сместиться: ссылка находит его по уникальному номеру
			if (c >= 0)
			{
				cellX = world.cells.xOf(c);
				cellY = world.cells.yOf(c);
			} else
			{
				tracked = null;
				lost = true;
			}
		} else if (!lost)
		{
			tracked = WorldEdits.inside(world, cellX, cellY) ? world.getBot(cellX, cellY) : null;
		}
		publish(world);
	}

	/** Снимает данные и отправляет в EDT */
	private void publish(World world)
	{
		if (cellX < 0)
		{
			SwingUtilities.invokeLater(() -> show(-1, -1, null, "Ничего не выбрано."));
			return;
		}
		final int x = cellX, y = cellY;
		if (tracked != null)
		{
			BotInfo info = BotInfo.capture(tracked);
			SwingUtilities.invokeLater(() -> show(x, y, info, null));
		} else
		{
			String note = lost ? "Объект исчез (съеден, стерт или мир заменен).\nПоследняя клетка: " + x + ", " + y
				: "Клетка: " + x + ", " + y + "\nПусто.";
			SwingUtilities.invokeLater(() -> show(x, y, null, note));
		}
	}

	// ====================== показ (EDT) ======================

	private void show(int x, int y, BotInfo info, String note)
	{
		markX = x;
		markY = y;
		editButton.setEnabled(info != null && info.alive() == Bot.LV_ALIVE);
		if (info == null)
		{
			setSummary(note);
			swatch.setVisible(false);
			model.set(new String[0], -1);
			shownAdr = -1;
			return;
		}
		setSummary(info.summary());
		swatch.setVisible(info.alive() == Bot.LV_ALIVE);
		swatch.setBackground(new Color(info.rgb()));
		boolean alive = info.alive() == Bot.LV_ALIVE;
		model.set(info.genomeRows(), alive ? info.adr() : -1);
		// прокручиваем к текущей команде, только когда она сменилась (иначе нельзя было бы листать геном самому)
		if (alive && (info.adr() != shownAdr || x != shownX || y != shownY))
			list.ensureIndexIsVisible(info.adr());
		shownAdr = alive ? info.adr() : -1;
		shownX = x;
		shownY = y;
	}

	private void setSummary(String text)
	{
		if (!text.equals(summary.getText()))
			summary.setText(text);
	}

	/** Модель списка: строки генома, обновляется на месте и сообщает об изменении только если что-то поменялось */
	private static final class GenomeModel extends AbstractListModel<String>
	{
		private String[] rows = new String[0];
		private int adr = -1;

		void set(String[] newRows, int newAdr)
		{
			boolean sameSize = newRows.length == rows.length;
			boolean same = sameSize && newAdr == adr && Arrays.equals(newRows, rows);
			if (same)
				return;
			int old = rows.length;
			rows = newRows;
			adr = newAdr;
			int n = newRows.length;
			if (n > old)
			{
				if (old > 0)
					fireContentsChanged(this, 0, old - 1);
				fireIntervalAdded(this, old, n - 1);
			} else if (n < old)
			{
				if (n > 0)
					fireContentsChanged(this, 0, n - 1);
				fireIntervalRemoved(this, n, old - 1);
			} else if (n > 0)
			{
				fireContentsChanged(this, 0, n - 1);
			}
		}

		@Override
		public int getSize()
		{
			return rows.length;
		}

		@Override
		public String getElementAt(int index)
		{
			return (index == adr ? "► " : "  ") + rows[index];
		}

		boolean isCurrent(int index)
		{
			return index == adr;
		}
	}

	/** Выделение мышью в списке не нужно: подсветка только у текущей команды */
	private static final class NoSelection extends DefaultListSelectionModel
	{
		NoSelection()
		{
			setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		}

		@Override
		public void setSelectionInterval(int index0, int index1)
		{
		}

		@Override
		public void addSelectionInterval(int index0, int index1)
		{
		}
	}

	private final class RowRenderer extends DefaultListCellRenderer
	{
		private final Font plain = new Font(Font.MONOSPACED, Font.PLAIN, 12);
		private final Font bold = plain.deriveFont(Font.BOLD);

		@Override
		public Component getListCellRendererComponent(JList<?> l, Object value, int index, boolean selected, boolean focus)
		{
			super.getListCellRendererComponent(l, value, index, false, false);
			boolean current = model.isCurrent(index);
			setFont(current ? bold : plain);
			setOpaque(true);
			setBackground(current ? new Color(255, 205, 90) : Color.WHITE);
			setForeground(current ? Color.BLACK : new Color(40, 40, 40));
			return this;
		}
	}
}
