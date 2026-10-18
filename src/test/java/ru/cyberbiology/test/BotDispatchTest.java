package ru.cyberbiology.test;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.SplittableRandom;

import org.junit.jupiter.api.Test;

import ru.cyberbiology.test.prototype.gene.IBotGeneController;

/**
 * T13: выполнение команд через {@code switch} ({@link Bot#runCommand(int, boolean)}) должно давать ровно то же,
 * что прежний вызов обработчика {@code geneController[command].onGene(bot)} (классы gene/* - эталон).
 *
 * Для каждой команды 0..63, обоих наборов правил ({@link World#fixedRules}) и многих случайных окрестностей
 * строятся два одинаковых маленьких мира; в одном команда выполняется обработчиком, в другом - switch.
 * Сравниваются результат (завершающая ли команда), состояние каждой клетки (включая связи многоклеточных
 * по координатам) и состояние генератора случайных чисел мира.
 *
 * T14: оба пути работают с одними и теми же массивами {@link Cells}; обработчики gene/* идут через фасад
 * {@link Bot} (интерфейс IBot), switch - напрямую. Совпадение с прежней объектной реализацией проверяют
 * {@code GoldenHashTest} и {@code DeterminismTest}.
 *
 * Запуск: {@code gradlew.bat test --tests "*BotDispatchTest*"}.
 */
class BotDispatchTest
{
	static final int W = 7;
	static final int H = 9;
	static final int TRIALS = 400;

	@Test
	void switchMatchesGeneControllersFixedRules()
	{
		checkAllCommands(true);
	}

	@Test
	void switchMatchesGeneControllersOldRules()
	{
		checkAllCommands(false);
	}

	private static void checkAllCommands(boolean fixed)
	{
		IBotGeneController[] table = fixed ? Bot.geneController : Bot.geneControllerOld;
		for (int trial = 0; trial < TRIALS; trial++)
		{
			for (int command = 0; command < Bot.MIND_SIZE; command++)
			{
				World a = randomWorld(trial, command, fixed);
				World b = randomWorld(trial, command, fixed);
				Bot botA = a.getBot(W / 2, centerY(trial));
				Bot botB = b.getBot(W / 2, centerY(trial));

				boolean endA;
				IBotGeneController c = table[command];
				if (c != null)
					endA = c.onGene(botA);
				else
				{
					botA.incCommandAddress(command); // как в прежнем Bot.step(): безусловный переход
					endA = true;
				}
				boolean endB = botB.runCommand(command, fixed);

				String where = "команда " + command + ", fixedRules=" + fixed + ", опыт " + trial;
				assertEquals(endA, endB, where + ": завершающая?");
				assertEquals(describe(a), describe(b), where);
				assertEquals(a.getRandom().nextLong(), b.getRandom().nextLong(), where + ": генератор случайных чисел");
			}
		}
	}

	@Test
	void sinkMatchesMoveDown()
	{
		for (int trial = 0; trial < 2000; trial++)
		{
			World a = randomWorld(trial, 0, true);
			World b = randomWorld(trial, 0, true);
			int x = W / 2;
			int y = centerY(trial);
			Bot orgA = a.getBot(x, y);
			Bot orgB = b.getBot(x, y);
			orgA.setAlive(Bot.LV_ORGANIC_SINK);
			orgB.setAlive(Bot.LV_ORGANIC_SINK);
			boolean movedA = orgA.move(5, 1) == 2; // прежний код в Bot.step() для органики
			boolean movedB = orgB.sink();
			assertEquals(movedA, movedB, "опыт " + trial);
			assertEquals(describe(a), describe(b), "опыт " + trial);
		}
	}

	/** Клетка проверяемого бота: в том числе у верхней и нижней стены. */
	private static int centerY(int trial)
	{
		return trial % H;
	}

	/**
	 * Мир W x H, однозначно задаваемый (trial, command): случайные боты, органика, пустые клетки,
	 * цепочки многоклеточных; в центре - живой бот, у которого по адресу adr стоит command.
	 */
	private static World randomWorld(int trial, int command, boolean fixed)
	{
		SplittableRandom r = new SplittableRandom(trial * 1000L + command);
		World world = new World(null, W, H, 77 + trial);
		world.fixedRules = fixed;
		for (int x = 0; x < W; x++)
		{
			for (int y = 0; y < H; y++)
			{
				int kind = r.nextInt(10);
				if (kind < 3)
					continue; // пусто
				int alive = kind < 5 ? (r.nextBoolean() ? Bot.LV_ORGANIC_SINK : Bot.LV_ORGANIC_HOLD) : Bot.LV_ALIVE;
				world.cells.spawn(x, y);
				Bot b = world.getBot(x, y);
				b.setAlive(alive);
				fill(b, r);
			}
		}
		// проверяемый бот
		int cx = W / 2;
		int cy = centerY(trial);
		world.cells.spawn(cx, cy);
		Bot center = world.getBot(cx, cy);
		fill(center, r);
		center.setGene(center.getAdr(), command);
		// цепочки многоклеточных: соседние по горизонтали живые боты, у каждого не больше одной связи в каждую сторону
		for (int y = 0; y < H; y++)
		{
			for (int x = 0; x + 1 < W; x++)
			{
				Bot left = world.getBot(x, y);
				Bot right = world.getBot(x + 1, y);
				if (left != null && right != null && left.getAlive() == Bot.LV_ALIVE && right.getAlive() == Bot.LV_ALIVE
						&& left.getNext() == null && right.getPrev() == null && r.nextInt(3) == 0)
				{
					left.linkNext(right);
				}
			}
		}
		// родня: иногда сосед получает почти тот же геном
		for (int i = 0; i < 3; i++)
		{
			Bot other = world.getBot(r.nextInt(W), r.nextInt(H));
			if (other != null && !other.equals(center) && r.nextBoolean())
			{
				other.setMind(center.getMind());
				if (r.nextBoolean())
					other.setGene(r.nextInt(Bot.MIND_SIZE), r.nextInt(Bot.MIND_SIZE));
			}
		}
		return world;
	}

	private static void fill(Bot b, SplittableRandom r)
	{
		b.setAdr(r.nextInt(Bot.MIND_SIZE));
		// здоровье: и около порогов (деление 150, смерть), и большое
		b.setHealth(r.nextInt(4) == 0 ? r.nextInt(-20, 200) : r.nextInt(0, 1500));
		b.setMineral(r.nextInt(3) == 0 ? r.nextInt(0, 120) : r.nextInt(0, 1000));
		b.setDirection(r.nextInt(8));
		int red = r.nextInt(256);
		int green = r.nextInt(256);
		b.setColor(red, green, r.nextInt(256));
		for (int i = 0; i < Bot.MIND_SIZE; i++)
			b.setGene(i, r.nextInt(Bot.MIND_SIZE));
	}

	/** Полное состояние мира текстом (для понятного сообщения при расхождении). */
	private static String describe(World world)
	{
		StringBuilder sb = new StringBuilder();
		for (int y = 0; y < world.height; y++)
		{
			for (int x = 0; x < world.width; x++)
			{
				Cells s = world.cells;
				int c = s.index(x, y);
				if (s.isEmpty(c))
					continue;
				sb.append('[').append(x).append(',').append(y).append("] serial=").append(s.serial[c])
						.append(" alive=").append(s.alive[c]).append(" hp=").append(s.health[c]).append(" min=")
						.append(s.mineral[c]).append(" adr=").append(s.adr[c]).append(" dir=").append(s.direction[c])
						.append(" rgb=").append(s.red[c]).append('/').append(s.green[c]).append('/').append(s.blue[c])
						.append(" prev=").append(link(s, s.mprev[c])).append(" next=").append(link(s, s.mnext[c]))
						.append(" last=").append(s.lastStep[c]).append(" org=").append(s.organicSince[c])
						.append(" mind=");
				for (byte g : s.genome(c))
					sb.append(g).append(' ');
				sb.append('\n');
			}
		}
		return sb.toString();
	}

	private static String link(Cells s, int c)
	{
		return c < 0 ? "-" : s.xOf(c) + "," + s.yOf(c);
	}
}
