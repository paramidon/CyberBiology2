package ru.cyberbiology.test.view;

import java.util.ArrayList;
import java.util.List;

import ru.cyberbiology.test.Cells;
import ru.cyberbiology.test.prototype.view.LegendEntry;

public class ViewBasic extends AbstractView
{

	public ViewBasic()
	{
		// TODO Auto-generated constructor stub
	}
	@Override
	public String getName()
	{
		// Отображение ...
		return "Базовое";
	}
	@Override
	public List<LegendEntry> getLegend()
	{
		List<LegendEntry> legend = new ArrayList<>(commonLegend());
		legend.addAll(botColorLegend());
		return legend;
	}
	@Override
	protected int aliveColor(Cells cells, int c)
	{
		return botColor(cells, c);
	}
}
