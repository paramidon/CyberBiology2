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

	public ProjectProperties getProperties();

	public Bot[][] getWorldArray();

	public void restoreLinks();

	/** генератор случайных чисел мира (с зерном) */
	public SplittableRandom getRandom();

}
