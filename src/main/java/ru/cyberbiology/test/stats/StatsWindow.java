package ru.cyberbiology.test.stats;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.io.File;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.function.Supplier;

import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JToolBar;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * Окно «Статистика»: четыре линейных графика, обновляются раз в полсекунды, пока окно открыто,
 * и экспорт накопленной истории в CSV. Создавать и пользоваться - в EDT.
 */
public class StatsWindow extends JFrame
{
	private static final Color RED = new Color(0xD33B3B);
	private static final Color GREEN = new Color(0x2E9E48);
	private static final Color BLUE = new Color(0x2F6FD0);
	private static final Color ORANGE = new Color(0xE08A1E);
	private static final Color GRAY = new Color(0x707070);

	private final StatsCollector collector;
	/** стартовая папка диалога экспорта (может вернуть null) */
	private final Supplier<String> exportDirectory;
	private final List<LineChart> charts;
	private final JLabel countLabel = new JLabel();
	private final Timer timer;

	public StatsWindow(StatsCollector collector, Supplier<String> exportDirectory)
	{
		super("Статистика");
		this.collector = collector;
		this.exportDirectory = exportDirectory;

		charts = List.of(
				new LineChart("Популяция", false,
						List.of(new LineChart.Series("живые", GREEN, s -> s.population()),
								new LineChart.Series("органика", GRAY, s -> s.organic()))),
				new LineChart("Средние значения", false,
						List.of(new LineChart.Series("энергия", ORANGE, StatsSample::avgHealth),
								new LineChart.Series("минералы", BLUE, StatsSample::avgMineral))),
				new LineChart("Различных геномов", false,
						List.of(new LineChart.Series("геномов", RED, s -> s.distinctGenomes()))),
				new LineChart("Состав популяции", true,
						List.of(new LineChart.Series("хищники", RED, StatsSample::predatorShare),
								new LineChart.Series("фотосинтез", GREEN, StatsSample::plantShare),
								new LineChart.Series("минералы", BLUE, StatsSample::mineralShare))));

		JPanel grid = new JPanel(new GridLayout(2, 2, 6, 6));
		grid.setBackground(Color.LIGHT_GRAY);
		for (LineChart chart : charts)
			grid.add(chart);

		JToolBar bar = new JToolBar();
		bar.setFloatable(false);
		JButton exportButton = new JButton("Экспорт CSV…");
		exportButton.addActionListener(e -> exportCsv());
		bar.add(exportButton);
		JButton clearButton = new JButton("Очистить");
		clearButton.setToolTipText("Удалить накопленную историю");
		clearButton.addActionListener(e ->
		{
			collector.clear();
			refresh();
		});
		bar.add(clearButton);
		bar.addSeparator();
		bar.add(countLabel);

		getContentPane().add(bar, BorderLayout.NORTH);
		getContentPane().add(grid, BorderLayout.CENTER);
		setPreferredSize(new Dimension(1000, 640));
		setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
		pack();
		setLocationByPlatform(true);

		timer = new Timer(500, e -> refresh());
		timer.setInitialDelay(0);
	}

	/** Показывает окно и запускает обновление графиков. */
	public void showWindow()
	{
		refresh();
		timer.start();
		setVisible(true);
		toFront();
	}

	@Override
	public void setVisible(boolean visible)
	{
		super.setVisible(visible);
		if (!visible)
			timer.stop(); // скрытое окно графики не обновляет
	}

	private void refresh()
	{
		StatsSample[] data = collector.snapshot();
		for (LineChart chart : charts)
			chart.setSamples(data);
		countLabel.setText(" точек: " + data.length + " / " + collector.capacity());
	}

	private void exportCsv()
	{
		StatsSample[] data = collector.snapshot();
		if (data.length == 0)
		{
			JOptionPane.showMessageDialog(this, "Нет данных для экспорта", "Статистика", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		JFileChooser chooser = new JFileChooser();
		String dir = exportDirectory.get();
		if (dir != null && !dir.isEmpty() && new File(dir).isDirectory())
			chooser.setCurrentDirectory(new File(dir));
		chooser.setFileFilter(new FileNameExtensionFilter("CSV (*.csv)", "csv"));
		chooser.setSelectedFile(new File(chooser.getCurrentDirectory(), "stats.csv"));
		if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION)
			return;
		File file = chooser.getSelectedFile();
		if (!file.getName().toLowerCase().endsWith(".csv"))
			file = new File(file.getPath() + ".csv");
		try (Writer out = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8))
		{
			StatsCsv.write(data, out);
		} catch (IOException ex)
		{
			JOptionPane.showMessageDialog(this, "Не удалось сохранить файл:\n" + ex.getMessage(), "Статистика",
					JOptionPane.ERROR_MESSAGE);
		}
	}
}
