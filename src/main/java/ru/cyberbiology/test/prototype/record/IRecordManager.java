package ru.cyberbiology.test.prototype.record;

import java.io.File;

import ru.cyberbiology.test.Cells;

public interface IRecordManager
{

	public int getBufferSize();

	public int getFrameSavedCounter();

	public int getFrameSkipSize();

	public boolean isRecording();

	public void startFrame();

	public void startRecording();

	public void stopFrame();

	public boolean stopRecording();

	/** Записать в текущий кадр бота из клетки c */
	public void writeBot(Cells cells, int c);

	//public void save(File selectedFile);

	public boolean haveRecord();

	public void makeSnapShot();

	/**
	 * Ждет, пока запись допишется на диск.
	 * @param timeoutMillis 0 - ждать без ограничения
	 * @return true, если запись завершена
	 */
	public boolean awaitSaved(long timeoutMillis);

	//public void deleteRecord();

}
