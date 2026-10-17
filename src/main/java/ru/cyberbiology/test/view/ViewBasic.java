package ru.cyberbiology.test.view;

import ru.cyberbiology.test.Bot;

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
	protected int aliveColor(Bot bot)
	{
		return botColor(bot);
	}
}
