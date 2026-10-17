package ru.cyberbiology.test.tools;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import javax.swing.filechooser.FileNameExtensionFilter;

import ru.cyberbiology.test.Bot;

/**
 * Редактор генома (T12): окно с 64 ячейками генома в виде сетки 8×8. В каждой ячейке - номер ячейки, число
 * и подпись: имя команды из {@code getDescription} либо «переход +N», если у числа нет команды.
 *
 * Правка: щелчок по ячейке выбирает ее, дальше значение задается списком команд или числом 0..63 (поле числа
 * и список связаны). Кнопки: «Применить» (куда - решает {@link Target}: живой бот через очередь правок мира или
 * буфер инструмента «Бот»), «В буфер», «Сбросить», шаблон (Адам/Хищник/Случайный), «Загрузить…»/«Сохранить…»
 * (текстовые файлы, формат - {@link GenomeText}). Ошибки файлов показываются в окне.
 *
 * Окно не модальное: мир продолжает работать, а применить правки можно в любой момент. Использовать только из EDT.
 */
public final class GenomeEditor extends JDialog
{
	/** Применение генома; результат (текст для строки состояния) можно сообщить из любого потока. */
	@FunctionalInterface
	public interface Applier
	{
		void apply(byte[] genome, Consumer<String> report);
	}

	/**
	 * Что редактируем.
	 *
	 * @param title      заголовок окна
	 * @param genome     исходный геном (64 значения)
	 * @param applyLabel подпись кнопки применения
	 * @param applier    применить геном (для бота - через {@code world.enqueue})
	 * @param toBuffer   положить геном в буфер инструмента «Бот» или {@code null} (тогда кнопки «В буфер» нет)
	 */
	public record Target(String title, byte[] genome, String applyLabel, Applier applier, Applier toBuffer)
	{
	}

	private static final Color CHANGED = new Color(255, 240, 170);
	private static final Color SELECTED = new Color(180, 210, 255);
	private static final int COLS = 8;

	/** Папка последнего открытия/сохранения, общая для всех окон редактора */
	private static File lastDir;

	private final Target target;
	private byte[] current;
	private byte[] original;
	private int selected;
	private boolean syncing;

	private final List<CellView> cells = new ArrayList<>();
	private final JSpinner spinner = new JSpinner(new SpinnerNumberModel(0, 0, Bot.MIND_SIZE - 1, 1));
	private final JComboBox<String> commandBox = new JComboBox<>();
	private final JLabel selectedLabel = new JLabel();
	private final JLabel status = new JLabel(" ");
	private final JComboBox<GenomePreset> templateBox = new JComboBox<>();

	private GenomeEditor(Window owner, Target target)
	{
		super(owner, target.title(), ModalityType.MODELESS);
		this.target = target;
		this.current = GenomeText.normalized(target.genome());
		this.original = current.clone();
		setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
		addWindowListener(new WindowAdapter()
		{
			@Override
			public void windowClosing(WindowEvent e)
			{
				close();
			}
		});

		JPanel grid = new JPanel(new GridLayout(Bot.MIND_SIZE / COLS, COLS, 3, 3));
		grid.setBorder(BorderFactory.createEmptyBorder(6, 6, 3, 6));
		for (int i = 0; i < Bot.MIND_SIZE; i++)
		{
			CellView cell = new CellView(i);
			cells.add(cell);
			grid.add(cell);
		}

		add(grid, BorderLayout.CENTER);
		add(buildBottom(), BorderLayout.SOUTH);
		refreshAll();
		select(0, false);
		pack();
		setLocationRelativeTo(owner);
	}

	/** Открывает окно редактора. Вызывать в EDT. */
	public static GenomeEditor open(Window owner, Target target)
	{
		GenomeEditor editor = new GenomeEditor(owner, target);
		editor.setVisible(true);
		return editor;
	}

	// ====================== сборка окна ======================

	private JPanel buildBottom()
	{
		JPanel bottom = new JPanel(new BorderLayout());
		bottom.setBorder(BorderFactory.createEmptyBorder(0, 6, 6, 6));

		// выбранная ячейка: число и команда
		JPanel edit = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
		edit.add(selectedLabel);
		edit.add(new JLabel("значение 0–63:"));
		spinner.setToolTipText("Число 0–63: команда, а если у числа нет команды - переход на столько ячеек вперед");
		spinner.setPreferredSize(new Dimension(60, spinner.getPreferredSize().height));
		edit.add(spinner);
		edit.add(new JLabel("команда:"));
		for (int v = 0; v < Bot.MIND_SIZE; v++)
			commandBox.addItem(String.format("%2d - %s", v, GenomeText.describe(v)));
		commandBox.setMaximumRowCount(20);
		commandBox.setToolTipText("Список всех 64 значений: команды и переходы");
		edit.add(commandBox);
		spinner.addChangeListener(e ->
		{
			if (!syncing)
				setSelectedValue(((Number) spinner.getValue()).intValue());
		});
		commandBox.addActionListener(e ->
		{
			if (!syncing && commandBox.getSelectedIndex() >= 0)
				setSelectedValue(commandBox.getSelectedIndex());
		});

		// шаблоны и файлы
		JPanel files = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
		files.add(new JLabel("Шаблон:"));
		for (GenomePreset preset : GenomePresets.builtIn())
			templateBox.addItem(preset);
		files.add(templateBox);
		JButton templateButton = new JButton("Подставить");
		templateButton.setToolTipText("Заменить весь геном в редакторе выбранным шаблоном (в мир не попадает, пока не нажато «Применить»)");
		templateButton.addActionListener(e -> useTemplate());
		files.add(templateButton);
		JButton load = new JButton("Загрузить…");
		load.setToolTipText("Прочитать геном из текстового файла");
		load.addActionListener(e -> loadFile());
		files.add(load);
		JButton save = new JButton("Сохранить…");
		save.setToolTipText("Записать геном из редактора в текстовый файл");
		save.addActionListener(e -> saveFile());
		files.add(save);

		// применение
		JPanel apply = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
		JButton applyButton = new JButton(target.applyLabel());
		applyButton.addActionListener(e -> apply(target.applier()));
		apply.add(applyButton);
		if (target.toBuffer() != null)
		{
			JButton toBuffer = new JButton("В буфер");
			toBuffer.setToolTipText("Положить геном в буфер: инструмент «Бот» с набором «Из буфера» будет ставить ботов с ним");
			toBuffer.addActionListener(e -> apply(target.toBuffer()));
			apply.add(toBuffer);
		}
		JButton reset = new JButton("Сбросить");
		reset.setToolTipText("Вернуть геном, каким он был при последнем применении (или при открытии)");
		reset.addActionListener(e ->
		{
			current = original.clone();
			refreshAll();
			info("Сброшено.");
		});
		apply.add(reset);
		JButton close = new JButton("Закрыть");
		close.addActionListener(e -> close());
		apply.add(close);

		JPanel rows = new JPanel(new GridLayout(0, 1));
		rows.add(edit);
		rows.add(files);
		rows.add(apply);
		bottom.add(rows, BorderLayout.CENTER);
		status.setBorder(BorderFactory.createEmptyBorder(2, 8, 0, 0));
		bottom.add(status, BorderLayout.SOUTH);
		return bottom;
	}

	// ====================== правка ======================

	private void select(int index, boolean focusEditor)
	{
		selected = index;
		for (CellView c : cells)
			c.repaint();
		syncControls();
		if (focusEditor)
		{
			// чтобы можно было сразу набрать число и нажать Enter
			spinner.requestFocusInWindow();
			if (spinner.getEditor() instanceof JSpinner.DefaultEditor ed)
				ed.getTextField().selectAll();
		}
	}

	private void syncControls()
	{
		syncing = true;
		try
		{
			selectedLabel.setText("Ячейка " + selected + ":");
			spinner.setValue((int) current[selected]);
			commandBox.setSelectedIndex(current[selected]);
		} finally
		{
			syncing = false;
		}
	}

	private void setSelectedValue(int value)
	{
		if (value < 0 || value >= Bot.MIND_SIZE)
			return;
		current[selected] = (byte) value;
		cells.get(selected).repaint();
		syncControls();
		info(null);
	}

	private void refreshAll()
	{
		for (CellView c : cells)
		{
			c.repaint();
			c.setToolTipText("Ячейка " + c.index);
		}
		syncControls();
	}

	private void useTemplate()
	{
		GenomePreset preset = (GenomePreset) templateBox.getSelectedItem();
		if (preset == null)
			return;
		byte[] g = preset.create(new SplittableRandom());
		if (g == null)
			return;
		current = GenomeText.normalized(g);
		refreshAll();
		info("Подставлен шаблон «" + preset.name() + "». В мир изменения попадут после «" + target.applyLabel() + "».");
	}

	private boolean isChanged()
	{
		return !java.util.Arrays.equals(current, original);
	}

	private void apply(Applier applier)
	{
		byte[] snapshot = current.clone();
		boolean toWorld = applier == target.applier();
		applier.apply(snapshot, text -> SwingUtilities.invokeLater(() -> info(text)));
		if (toWorld)
		{
			original = snapshot; // подсветка изменений - относительно последнего применения
			for (CellView c : cells)
				c.repaint();
		}
	}

	private void close()
	{
		if (isChanged())
		{
			int answer = JOptionPane.showConfirmDialog(this, "Есть изменения, которые не применены. Закрыть без применения?",
				"Редактор генома", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
			if (answer != JOptionPane.YES_OPTION)
				return;
		}
		dispose();
	}

	// ====================== файлы ======================

	private JFileChooser chooser()
	{
		JFileChooser chooser = new JFileChooser(lastDir);
		chooser.setFileFilter(new FileNameExtensionFilter("Геном (*.genome.txt, *.txt)", "txt"));
		return chooser;
	}

	private void loadFile()
	{
		JFileChooser chooser = chooser();
		chooser.setDialogTitle("Загрузить геном");
		if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION)
			return;
		File file = chooser.getSelectedFile();
		lastDir = file.getParentFile();
		try
		{
			byte[] g = GenomeText.load(file.toPath());
			current = g;
			refreshAll();
			info("Загружено из " + file.getName() + ". В мир изменения попадут после «" + target.applyLabel() + "».");
		} catch (GenomeText.GenomeFormatException e)
		{
			error("Не удалось загрузить геном из файла " + file.getName() + ":\n" + e.getMessage());
		}
	}

	private void saveFile()
	{
		JFileChooser chooser = chooser();
		chooser.setDialogTitle("Сохранить геном");
		chooser.setSelectedFile(new File(lastDir, "геном.genome.txt"));
		if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION)
			return;
		File file = chooser.getSelectedFile();
		if (!file.getName().contains("."))
			file = new File(file.getParentFile(), file.getName() + ".genome.txt");
		lastDir = file.getParentFile();
		if (file.exists() && JOptionPane.showConfirmDialog(this, "Файл " + file.getName() + " уже есть. Заменить?",
			"Сохранить геном", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE) != JOptionPane.YES_OPTION)
			return;
		try
		{
			GenomeText.save(file.toPath(), current);
			info("Сохранено в " + file.getName());
		} catch (IOException e)
		{
			error("Не удалось сохранить файл " + file.getName() + ":\n" + e.getMessage());
		}
	}

	// ====================== сообщения ======================

	private void info(String text)
	{
		status.setForeground(Color.DARK_GRAY);
		status.setText(text == null || text.isEmpty() ? " " : text);
	}

	private void error(String text)
	{
		status.setForeground(new Color(170, 30, 30));
		status.setText(text.replace('\n', ' '));
		JOptionPane.showMessageDialog(this, text, "Редактор генома", JOptionPane.ERROR_MESSAGE);
	}

	// ====================== ячейка ======================

	/** Одна ячейка сетки: номер, значение и подпись; щелчок выбирает ее. */
	private final class CellView extends JComponent
	{
		private final int index;
		private final Font small = new Font(Font.SANS_SERIF, Font.PLAIN, 10);
		private final Font big = new Font(Font.SANS_SERIF, Font.BOLD, 14);

		CellView(int index)
		{
			this.index = index;
			setPreferredSize(new Dimension(128, 62));
			addMouseListener(new MouseAdapter()
			{
				@Override
				public void mousePressed(MouseEvent e)
				{
					select(index, true);
				}
			});
		}

		@Override
		public String getToolTipText(MouseEvent e)
		{
			int v = current[index];
			return "Ячейка " + index + ": " + v + " - " + GenomeText.describe(v);
		}

		@Override
		protected void paintComponent(Graphics g0)
		{
			Graphics2D g = (Graphics2D) g0.create();
			try
			{
				g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
				int w = getWidth(), h = getHeight();
				int value = current[index];
				boolean changed = value != original[index];
				g.setColor(index == selected ? SELECTED : changed ? CHANGED : Color.WHITE);
				g.fillRect(0, 0, w, h);
				g.setColor(index == selected ? new Color(40, 90, 200) : Color.GRAY);
				g.drawRect(0, 0, w - 1, h - 1);
				if (index == selected)
					g.drawRect(1, 1, w - 3, h - 3);

				boolean command = GenomeText.isCommand(value);
				g.setFont(small);
				g.setColor(Color.GRAY);
				String idx = "#" + index;
				FontMetrics sm = g.getFontMetrics();
				g.drawString(idx, w - 4 - sm.stringWidth(idx), 12);

				g.setFont(big);
				g.setColor(command ? Color.BLACK : new Color(90, 90, 90));
				g.drawString(String.valueOf(value), 5, 16);

				g.setFont(small);
				g.setColor(command ? new Color(20, 70, 20) : new Color(110, 110, 110));
				int y = 29;
				for (String line : wrap(GenomeText.describe(value), sm, w - 10, 3))
				{
					g.drawString(line, 5, y);
					y += sm.getHeight() - 1;
				}
			} finally
			{
				g.dispose();
			}
		}
	}

	/** Разбивает текст на строки по ширине (не больше {@code maxLines}; последняя при нехватке места обрезается) */
	static List<String> wrap(String text, FontMetrics fm, int width, int maxLines)
	{
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		String[] words = text.split(" ");
		for (int i = 0; i < words.length; i++)
		{
			String candidate = line.length() == 0 ? words[i] : line + " " + words[i];
			if (fm.stringWidth(candidate) <= width || line.length() == 0)
			{
				line = new StringBuilder(candidate);
			} else
			{
				lines.add(line.toString());
				line = new StringBuilder(words[i]);
			}
			if (lines.size() == maxLines)
				break;
		}
		if (lines.size() < maxLines && line.length() > 0)
			lines.add(line.toString());
		// строка длиннее ширины или не поместились все слова
		for (int i = 0; i < lines.size(); i++)
		{
			String s = lines.get(i);
			boolean last = i == lines.size() - 1;
			boolean cut = last && lines.size() == maxLines && !String.join(" ", lines).equals(text);
			if (cut)
				s += "…";
			while (s.length() > 1 && fm.stringWidth(s) > width)
				s = s.substring(0, s.length() - (s.endsWith("…") ? 2 : 1)) + "…";
			lines.set(i, s);
		}
		return lines;
	}
}
