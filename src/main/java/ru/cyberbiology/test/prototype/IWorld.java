package ru.cyberbiology.test.prototype;

import java.util.Collection;
import java.util.SplittableRandom;

import ru.cyberbiology.test.BotData;
import ru.cyberbiology.test.Cells;
import ru.cyberbiology.test.util.ProjectProperties;

public interface IWorld
{

	public int getWidth();

	public int getHeight();

	public void setSize(int width, int height);

	/** Раскладывает ботов по клеткам и восстанавливает связи многоклеточных */
	public void setBots(Collection<BotData> bots);

	public void paint();

	/** Настройки проекта; {@code null}, если у мира нет окна (тесты, бенчмарк). */
	public ProjectProperties getProperties();

	/** Сообщить об ошибке пользователю (окно показывает диалог, без окна - только stderr). Любой поток. */
	public void reportError(String message);

	/** Клетки мира (плоские массивы) */
	public Cells getCells();

	/** генератор случайных чисел мира (с зерном) */
	public SplittableRandom getRandom();

}
