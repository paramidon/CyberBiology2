package ru.cyberbiology.test.prototype.record;

import java.io.File;

import ru.cyberbiology.test.prototype.IBot;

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

	public void writeBot(IBot bot, int x, int y);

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
