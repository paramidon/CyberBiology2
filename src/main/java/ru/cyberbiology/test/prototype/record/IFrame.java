package ru.cyberbiology.test.prototype.record;

import java.io.DataOutputStream;
import java.io.IOException;

import ru.cyberbiology.test.Cells;

public interface IFrame
{

	/** Добавить в кадр бота из клетки c (данные копируются сразу) */
	public void addBot(Cells cells, int c);

	public int save(DataOutputStream fileout) throws IOException;

}
