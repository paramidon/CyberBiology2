package ru.cyberbiology.test.prototype.view;

import java.awt.Image;
import java.util.List;

import javax.swing.JPanel;

import ru.cyberbiology.test.World;

public interface IView
{
	public Image paint(World world,JPanel canvas);

	public String getName();

	/**
	 * Легенда вида: что означает цвет клетки на карте. Панель легенды берёт её у текущего вида,
	 * поэтому новый вид описывает себя сам. По умолчанию легенды нет.
	 */
	public default List<LegendEntry> getLegend()
	{
		return List.of();
	}
}
