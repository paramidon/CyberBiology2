package ru.cyberbiology.test.prototype;

import java.util.SplittableRandom;

import ru.cyberbiology.test.Bot;
import ru.cyberbiology.test.util.ProjectProperties;

public interface IWorld
{

	public int getWidth();

	public int getHeight();

	public void setSize(int width, int height);

	public void setBot(Bot bot);

	public void paint();

	/** Настройки проекта; {@code null}, если у мира нет окна (тесты, бенчмарк). */
	public ProjectProperties getProperties();

	/** Сообщить об ошибке пользователю (окно показывает диалог, без окна - только stderr). Любой поток. */
	public void reportError(String message);

	public Bot[][] getWorldArray();

	public void restoreLinks();

	/** генератор случайных чисел мира (с зерном) */
	public SplittableRandom getRandom();

}
