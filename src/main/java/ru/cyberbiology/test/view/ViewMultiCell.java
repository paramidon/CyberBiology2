package ru.cyberbiology.test.view;

import java.util.ArrayList;
import java.util.List;

import ru.cyberbiology.test.Cells;
import ru.cyberbiology.test.prototype.view.LegendEntry;

public class ViewMultiCell extends AbstractView
{

	public ViewMultiCell()
	{
		// TODO Auto-generated constructor stub
	}
	@Override
	public String getName()
	{
		// Отображение ...
		return "Подсветить многоклеточных";
	}
	@Override
	public List<LegendEntry> getLegend()
	{
		List<LegendEntry> legend = new ArrayList<>(commonLegend());
		legend.add(LegendEntry.bot(MAGENTA, "Многоклеточный: звено цепочки",
			"Клетка, у которой есть связь с предыдущей клеткой (в том числе звено в середине цепочки, где есть обе связи)."));
		legend.add(LegendEntry.bot(BLACK, "Многоклеточный: конец цепочки",
			"Клетка, у которой есть только связь со следующей клеткой (начало цепочки)."));
		legend.add(LegendEntry.note("Одноклеточный бот", "Рисуется обычными цветами, как в базовом виде:"));
		legend.addAll(botColorLegend());
		return legend;
	}
	@Override
	protected int aliveColor(Cells cells, int c)
	{
		switch (cells.isMulti(c))
		{
			case 1:// - есть MPREV,
				return MAGENTA;
			case 2:// - есть MNEXT,
				return BLACK;
			case 3:// есть MPREV и MNEXT
				return MAGENTA;
			default:
				return botColor(cells, c);
		}
	}
}
