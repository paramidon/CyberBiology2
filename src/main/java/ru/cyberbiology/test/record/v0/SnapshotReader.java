package ru.cyberbiology.test.record.v0;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipInputStream;

import ru.cyberbiology.test.Bot;
import ru.cyberbiology.test.World;

/**
 * Общий читатель формата записи/снимка (v0): им пользуются и проигрыватель ({@link PlaybackManager}),
 * и загрузка снимка в живой мир.
 *
 * Формат (внутри zip): int версия, int ширина, int высота; затем кадры: int длина кадра
 * (число "единиц" 14 + MIND_SIZE на бота, 0 - конец), и у каждого бота поля в порядке
 * {@link RecordManager.Item#save}. Снимок ({@code *.frame.cb.zip}) - это один такой кадр.
 */
public final class SnapshotReader
{
	/** Расширение файла снимка мира */
	public static final String SNAPSHOT_SUFFIX = ".frame.cb.zip";

	/** Заголовок: версия формата и размеры мира */
	public record Header(int version, int width, int height)
	{
	}

	/** Прочитанный снимок: размеры и боты (еще не помещенные ни в какой мир). */
	public record Snapshot(int width, int height, List<Bot> bots)
	{
	}

	private SnapshotReader()
	{
	}

	/** Читает заголовок: версия, ширина, высота. */
	public static Header readHeader(DataInputStream in) throws IOException
	{
		int version = in.readInt();
		int width = in.readInt();
		int height = in.readInt();
		if (width < 1 || height < 1 || (long) width * height > Integer.MAX_VALUE / 8)
			throw new IOException("Недопустимые размеры мира: " + width + "x" + height);
		return new Header(version, width, height);
	}

	/**
	 * Читает один кадр.
	 * @return боты кадра или {@code null}, если это маркер конца (длина 0)
	 * @throws IOException файл оборван или поврежден (бот вне мира и т.п.)
	 */
	public static List<Bot> readFrame(DataInputStream in, World owner, int width, int height) throws IOException
	{
		int frameLength = in.readInt();
		if (frameLength == 0)
			return null;
		List<Bot> bots = new ArrayList<>();
		int i = 0;
		while (i < frameLength)
		{
			Bot bot = new Bot(owner);
			bot.adr = in.readByte();
			bot.x = in.readInt();
			bot.y = in.readInt();
			bot.health = in.readInt();
			bot.mineral = in.readInt();
			bot.alive = in.readByte();
			bot.c_red = in.readInt();
			bot.c_green = in.readInt();
			bot.c_blue = in.readInt();
			bot.direction = in.readByte();
			bot.mprevX = in.readInt();
			bot.mprevY = in.readInt();
			bot.mnextX = in.readInt();
			bot.mnextY = in.readInt();
			i += 14;
			for (int m = 0; m < bot.mind.length; m++)
			{
				bot.mind[m] = in.readByte();
				i++;
			}
			checkBot(bot, width, height);
			bots.add(bot);
		}
		return bots;
	}

	/** Бот и его ссылки на соседей по цепочке должны лежать внутри мира (-1 = нет ссылки). */
	private static void checkBot(Bot bot, int width, int height) throws IOException
	{
		if (bot.x < 0 || bot.x >= width || bot.y < 0 || bot.y >= height)
			throw new IOException("Бот вне мира: (" + bot.x + ", " + bot.y + ")");
		if (!linkOk(bot.mprevX, bot.mprevY, width, height) || !linkOk(bot.mnextX, bot.mnextY, width, height))
			throw new IOException("Недопустимая ссылка многоклеточного у бота (" + bot.x + ", " + bot.y + ")");
		// значения, которые мир использует как индексы: с другими первый же ход бота падает
		if (bot.alive < Bot.LV_FREE || bot.alive > Bot.LV_ALIVE)
			throw new IOException("Недопустимое состояние бота (" + bot.x + ", " + bot.y + "): " + bot.alive);
		if (bot.adr < 0 || bot.adr >= Bot.MIND_SIZE)
			throw new IOException("Недопустимый адрес команды у бота (" + bot.x + ", " + bot.y + "): " + bot.adr);
		if (bot.direction < 0 || bot.direction > 7)
			throw new IOException("Недопустимое направление у бота (" + bot.x + ", " + bot.y + "): " + bot.direction);
		for (byte g : bot.mind)
			if (g < 0 || g >= Bot.MIND_SIZE)
				throw new IOException("Недопустимая команда в геноме бота (" + bot.x + ", " + bot.y + "): " + g);
	}

	private static boolean linkOk(int x, int y, int width, int height)
	{
		if (x < 0 || y < 0)
			return true; // нет ссылки (restoreLinks проверяет обе координаты на > -1)
		return x < width && y < height;
	}

	/**
	 * Читает файл снимка целиком, мир не трогает: при ошибке ничего не изменится.
	 * @param owner мир, которому будут принадлежать боты (нужен только конструктору {@link Bot})
	 */
	public static Snapshot readSnapshot(File file, World owner) throws IOException
	{
		try (ZipInputStream zip = new ZipInputStream(new FileInputStream(file)))
		{
			if (zip.getNextEntry() == null)
				throw new IOException("Пустой архив");
			DataInputStream in = new DataInputStream(zip);
			Header header = readHeader(in);
			List<Bot> bots = readFrame(in, owner, header.width(), header.height());
			if (bots == null)
				bots = new ArrayList<>(); // снимок пустого мира
			return new Snapshot(header.width(), header.height(), bots);
		}
	}
}
