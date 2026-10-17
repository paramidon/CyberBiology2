package ru.cyberbiology.test.record.v0;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.List;
import java.util.zip.ZipInputStream;

import ru.cyberbiology.test.Bot;
import ru.cyberbiology.test.World;
import ru.cyberbiology.test.prototype.IWorld;
import ru.cyberbiology.test.prototype.record.IFrame;
/**

* @author Nickolay
*
*/
public class PlaybackManager
{
	IWorld world;
	int width;
	int height;
	int frameCount;
	int[] frameSizes;
	List<IFrame> frames;
	//IFrame frame;
	Worker thread;
	File file;
	DataInputStream in;

	int frameNo	= 0;
	public PlaybackManager(IWorld world,File file)
	{
		this.world	= world;
		this.file	= file;

		try
		{
			ZipInputStream filein	= new ZipInputStream((new FileInputStream(file)));
			filein.getNextEntry();
			in = new DataInputStream(filein);
			SnapshotReader.Header header	= SnapshotReader.readHeader(in);
			this.width		= header.width();
			this.height		= header.height();
			world.setSize(width,height);
			if(file.getName().endsWith(SnapshotReader.SNAPSHOT_SUFFIX))
			{
				started = true;
				thread = new Worker();
				thread.run();// Запускаем как метод, без потока
			}else
			{
				this.frameCount	= in.readInt();
				//читаем общую информацию
				frameSizes	= new int[this.frameCount];
				for(int i=0;i<this.frameCount;i++)
				{
					int fno	= in.readInt();//номер фрейма
					frameSizes[i]=in.readInt();//длинна фрейма
				}
				//переключаемся на кадры
				filein.getNextEntry();

				started = true;
				thread = new Worker();
				thread.start();// Запускаем как поток
			}

		} catch (IOException e)
		{
			System.err.println("Не удалось открыть запись " + file + ": " + e);
			e.printStackTrace();
		}
	}

	volatile boolean started;
	/** Останавливает проигрывание */
	public void stop()
	{
		started = false;
		Worker t = thread;
		if (t != null && t != Thread.currentThread())
			t.interrupt();
	}
	class Worker extends Thread
	{
		public Worker()
		{
			this.setPriority(MAX_PRIORITY);
			this.setDaemon(true);
		}
		@Override
		public void run()
		{
			try
			{
				while(started)
				{
					List<Bot> bots	= SnapshotReader.readFrame(in,(World) world,width,height);
					if(bots==null)
						break;

					world.setSize(width,height);
					for(Bot bot : bots)
						world.setBot(bot);
					world.restoreLinks();
					frameNo++;
					world.paint();
					sleep(20);
				}
			} catch (IOException e)
			{
				System.err.println("Ошибка чтения записи " + file + ": " + e);
				e.printStackTrace();
			} catch (InterruptedException e)
			{
				// проигрывание остановлено (stop)
			} finally
			{
				try
				{
					in.close();
				} catch (IOException e)
				{
					e.printStackTrace();
				}
				thread	= null;
			}
		}
	}
}
