package ru.cyberbiology.test.tools;

import java.util.Collection;

import ru.cyberbiology.test.Bot;
import ru.cyberbiology.test.World;
import ru.cyberbiology.test.tools.Brush.Cell;

/**
 * Правки мира, которые делают инструменты. Все методы работают с матрицей напрямую,
 * поэтому вызывать их нужно только в потоке мира: {@code world.enqueue(w -> WorldEdits.erase(w, cells))}
 * (или напрямую в тесте, пока поток мира не запущен). Клетки за пределами мира пропускаются.
 */
public final class WorldEdits
{
	/** Энергия бота, поставленного инструментом (у Адама 990 - сразу делился бы) */
	public static final int PLACED_BOT_HEALTH = 500;
	/** Цвет поставленного бота - серый, как у Адама */
	public static final int PLACED_BOT_COLOR = 170;

	private WorldEdits()
	{
	}

	public static boolean inside(World world, int x, int y)
	{
		return x >= 0 && y >= 0 && x < world.width && y < world.height;
	}

	/** Ластик: убирает бота или органику; многоклеточные связи чистит {@code Bot.deleteBot}. Возвращает число убранных. */
	public static int erase(World world, Collection<Cell> cells)
	{
		int count = 0;
		for (Cell c : cells)
			if (erase(world, c.x(), c.y()))
				count++;
		return count;
	}

	public static boolean erase(World world, int x, int y)
	{
		if (!inside(world, x, y))
			return false;
		Bot bot = world.matrix[x][y];
		if (bot == null)
			return false;
		bot.deleteBot(bot);
		return true;
	}

	/** Ставит органику (тонущую) на пустые клетки; занятые не трогает. Возвращает число поставленных. */
	public static int placeOrganic(World world, Collection<Cell> cells)
	{
		int count = 0;
		for (Cell c : cells)
			if (placeOrganic(world, c.x(), c.y()))
				count++;
		return count;
	}

	public static boolean placeOrganic(World world, int x, int y)
	{
		if (!inside(world, x, y) || world.matrix[x][y] != null)
			return false;
		Bot organic = new Bot(world);
		organic.x = x;
		organic.y = y;
		organic.alive = Bot.LV_ORGANIC_SINK;
		organic.health = 0;
		world.setBot(organic);
		world.organicBorn(organic);
		return true;
	}

	/**
	 * Ставит ботов на пустые клетки, геном для каждой клетки берет у набора (по вызову на клетку).
	 * Занятые клетки не трогаются. Возвращает число поставленных ботов.
	 */
	public static int placeBots(World world, Collection<Cell> cells, GenomePreset preset)
	{
		int count = 0;
		for (Cell c : cells)
		{
			if (!inside(world, c.x(), c.y()) || world.matrix[c.x()][c.y()] != null)
				continue;
			byte[] genome = preset.create(world.getRandom());
			if (genome != null && placeBot(world, c.x(), c.y(), genome) != null)
				count++;
		}
		return count;
	}

	/**
	 * Ставит одного бота с данным геномом на пустую клетку. Возвращает бота или {@code null}, если клетка занята
	 * или вне мира. Команды приводятся к диапазону 0..63 (иначе мир упал бы на неизвестной команде).
	 * Направление случайное (генератор мира), энергия {@link #PLACED_BOT_HEALTH}, минералов нет.
	 */
	public static Bot placeBot(World world, int x, int y, byte[] genome)
	{
		if (!inside(world, x, y) || world.matrix[x][y] != null)
			return null;
		if (genome == null || genome.length != Bot.MIND_SIZE)
			throw new IllegalArgumentException("Геном должен быть из " + Bot.MIND_SIZE + " байт");
		Bot bot = new Bot(world);
		bot.x = x;
		bot.y = y;
		bot.adr = 0;
		bot.health = PLACED_BOT_HEALTH;
		bot.mineral = 0;
		bot.alive = Bot.LV_ALIVE;
		bot.c_red = PLACED_BOT_COLOR;
		bot.c_green = PLACED_BOT_COLOR;
		bot.c_blue = PLACED_BOT_COLOR;
		bot.direction = world.getRandom().nextInt(8);
		for (int i = 0; i < Bot.MIND_SIZE; i++)
			bot.mind[i] = (byte) Math.floorMod((int) genome[i], Bot.MIND_SIZE);
		world.setBot(bot);
		return bot;
	}

	/**
	 * Заменяет геном живого бота (редактор генома). Бот должен быть жив и стоять в своей клетке мира
	 * (его могли съесть или стереть, пока открыт редактор): иначе ничего не делает и возвращает {@code false}.
	 * Значения приводятся к 0..63, как при установке бота. Указатель команды (adr), энергия и прочее не меняются.
	 */
	public static boolean setGenome(World world, Bot bot, byte[] genome)
	{
		if (genome == null || genome.length != Bot.MIND_SIZE)
			throw new IllegalArgumentException("Геном должен быть из " + Bot.MIND_SIZE + " байт");
		if (bot == null || bot.alive != Bot.LV_ALIVE || !inside(world, bot.x, bot.y) || world.matrix[bot.x][bot.y] != bot)
			return false;
		byte[] g = GenomeText.normalized(genome);
		System.arraycopy(g, 0, bot.mind, 0, Bot.MIND_SIZE);
		return true;
	}

	/** Копия генома живого бота в клетке или {@code null} (пусто, органика, вне мира) */
	public static byte[] readGenome(World world, int x, int y)
	{
		if (!inside(world, x, y))
			return null;
		Bot bot = world.matrix[x][y];
		if (bot == null || bot.alive != Bot.LV_ALIVE)
			return null;
		return bot.mind.clone();
	}
}
