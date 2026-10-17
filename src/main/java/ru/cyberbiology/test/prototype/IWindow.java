package ru.cyberbiology.test.prototype;

import ru.cyberbiology.test.prototype.view.IView;
import ru.cyberbiology.test.util.ProjectProperties;

public interface IWindow
{

	public void paint();

	public void setView(IView view);

	public ProjectProperties getProperties();

	/** Показать пользователю сообщение об ошибке. Можно вызывать из любого потока. */
	public default void showError(String message)
	{
		System.err.println(message);
	}

}
