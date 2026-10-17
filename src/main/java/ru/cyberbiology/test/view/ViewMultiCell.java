package ru.cyberbiology.test.view;

import ru.cyberbiology.test.Bot;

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
	protected int aliveColor(Bot bot)
	{
		switch (bot.isMulti())
		{
			case 1:// - есть MPREV,
				return MAGENTA;
			case 2:// - есть MNEXT,
				return BLACK;
			case 3:// есть MPREV и MNEXT
				return MAGENTA;
			default:
				return botColor(bot);
		}
	}
}
