package ru.cyberbiology.test;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;

import ru.cyberbiology.test.util.ProjectProperties;

/**
 * Диалог «Параметры мира». Строится по {@link WorldParams#SPECS}.
 * «OK» сохраняет параметры в properties.xml и (если мир уже создан) передает их
 * потоку мира через {@code world.enqueue}: они вступают в силу между поколениями,
 * мир не пересоздается и не останавливается.
 */
public class WorldParamsDialog extends JDialog
{
	private final List<JSpinner> spinners = new ArrayList<>();
	private final MainWindow owner;

	private WorldParamsDialog(MainWindow owner, WorldParams current)
	{
		super(owner, "Параметры мира", true);
		this.owner = owner;

		JPanel grid = new JPanel(new GridBagLayout());
		grid.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
		GridBagConstraints c = new GridBagConstraints();
		c.insets = new Insets(2, 4, 2, 4);
		c.gridy = 0;
		for (WorldParams.Spec s : WorldParams.SPECS)
		{
			JSpinner spinner = createSpinner(s, s.getter().applyAsDouble(current));
			spinners.add(spinner);
			c.gridx = 0;
			c.anchor = GridBagConstraints.WEST;
			grid.add(new JLabel(s.label()), c);
			c.gridx = 1;
			grid.add(spinner, c);
			c.gridx = 2;
			JLabel hint = new JLabel(s.hint());
			hint.setEnabled(false);
			grid.add(hint, c);
			c.gridy++;
		}

		JLabel note = new JLabel("<html>Параметры применяются к текущему миру сразу (между поколениями) и "
				+ "сохраняются в properties.xml.<br>Размер мира задается размером окна при создании мира "
				+ "и здесь не меняется.</html>");
		note.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 12));

		JButton defaults = new JButton("По умолчанию");
		defaults.addActionListener(e -> fill(WorldParams.defaults()));
		JButton ok = new JButton("OK");
		ok.addActionListener(e -> apply());
		JButton cancel = new JButton("Отмена");
		cancel.addActionListener(e -> dispose());
		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
		buttons.add(defaults);
		buttons.add(ok);
		buttons.add(cancel);

		JPanel south = new JPanel(new BorderLayout());
		south.add(note, BorderLayout.CENTER);
		south.add(buttons, BorderLayout.SOUTH);

		setLayout(new BorderLayout());
		JScrollPane scroll = new JScrollPane(grid);
		scroll.setBorder(null);
		scroll.getVerticalScrollBar().setUnitIncrement(16);
		add(scroll, BorderLayout.CENTER);
		add(south, BorderLayout.SOUTH);
		getRootPane().setDefaultButton(ok);
		pack();
		// диалог не выше экрана: остальное прокручивается
		java.awt.Dimension size = getSize();
		size.height = Math.min(size.height, 700);
		setSize(size);
		setLocationRelativeTo(owner);
	}

	private static JSpinner createSpinner(WorldParams.Spec s, double value)
	{
		SpinnerNumberModel model = s.integer()
				? new SpinnerNumberModel((int) Math.round(value), (int) s.min(), (int) s.max(), 1)
				: new SpinnerNumberModel(value, s.min(), s.max(), 0.01);
		JSpinner spinner = new JSpinner(model);
		if (!s.integer())
			spinner.setEditor(new JSpinner.NumberEditor(spinner, "0.00##"));
		return spinner;
	}

	private void fill(WorldParams p)
	{
		for (int i = 0; i < spinners.size(); i++)
		{
			WorldParams.Spec s = WorldParams.SPECS.get(i);
			double v = s.getter().applyAsDouble(p);
			spinners.get(i).setValue(s.integer() ? (Object) (int) Math.round(v) : (Object) v);
		}
	}

	/** Собирает параметры из полей ввода. */
	private WorldParams read()
	{
		WorldParams p = new WorldParams();
		for (int i = 0; i < spinners.size(); i++)
		{
			try
			{
				spinners.get(i).commitEdit(); // принять текст, который пользователь не успел подтвердить
			} catch (java.text.ParseException e)
			{
				// остается последнее допустимое значение
			}
			WorldParams.SPECS.get(i).setter().set(p, ((Number) spinners.get(i).getValue()).doubleValue());
		}
		return p.clamp();
	}

	private void apply()
	{
		WorldParams p = read();
		ProjectProperties props = owner.getProperties();
		p.store(props);
		props.save();
		World world = MainWindow.world;
		if (world != null)
			world.enqueue(w -> w.setParams(p));
		dispose();
	}

	/** Показывает диалог (вызывать в EDT). */
	public static void show(MainWindow owner)
	{
		World world = MainWindow.world;
		WorldParams current = world != null ? world.getParams() : WorldParams.load(owner.getProperties());
		new WorldParamsDialog(owner, current).setVisible(true);
	}
}
