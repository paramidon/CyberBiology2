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
				Bot botA = a.matrix[W / 2][centerY(trial)];
				Bot botB = b.matrix[W / 2][centerY(trial)];

				boolean endA;
				IBotGeneController c = table[command];
				if (c != null)
					endA = c.onGene(botA);
				else
				{
					botA.botIncCommandAddress(botA, command); // как в прежнем Bot.step(): безусловный переход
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
			Bot orgA = a.matrix[x][y];
			Bot orgB = b.matrix[x][y];
			orgA.alive = Bot.LV_ORGANIC_SINK;
			orgB.alive = Bot.LV_ORGANIC_SINK;
			boolean movedA = orgA.botMove(orgA, 5, 1) == 2; // прежний код в Bot.step() для органики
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
				Bot b = new Bot(world);
				b.x = x;
				b.y = y;
				b.alive = kind < 5 ? (r.nextBoolean() ? Bot.LV_ORGANIC_SINK : Bot.LV_ORGANIC_HOLD) : Bot.LV_ALIVE;
				fill(b, r);
				world.matrix[x][y] = b;
			}
		}
		// проверяемый бот
		int cx = W / 2;
		int cy = centerY(trial);
		Bot center = new Bot(world);
		center.x = cx;
		center.y = cy;
		center.alive = Bot.LV_ALIVE;
		fill(center, r);
		center.mind[center.adr] = (byte) command;
		world.matrix[cx][cy] = center;
		// цепочки многоклеточных: соседние по горизонтали живые боты, у каждого не больше одной связи в каждую сторону
		for (int y = 0; y < H; y++)
		{
			for (int x = 0; x + 1 < W; x++)
			{
				Bot left = world.matrix[x][y];
				Bot right = world.matrix[x + 1][y];
				if (left != null && right != null && left.alive == Bot.LV_ALIVE && right.alive == Bot.LV_ALIVE
						&& left.mnext == null && right.mprev == null && r.nextInt(3) == 0)
				{
					left.mnext = right;
					right.mprev = left;
				}
			}
		}
		// родня: иногда сосед получает почти тот же геном
		for (int i = 0; i < 3; i++)
		{
			Bot other = world.matrix[r.nextInt(W)][r.nextInt(H)];
			if (other != null && other != center && r.nextBoolean())
			{
				System.arraycopy(center.mind, 0, other.mind, 0, Bot.MIND_SIZE);
				if (r.nextBoolean())
					other.mind[r.nextInt(Bot.MIND_SIZE)] = (byte) r.nextInt(Bot.MIND_SIZE);
			}
		}
		return world;
	}

	private static void fill(Bot b, SplittableRandom r)
	{
		b.adr = r.nextInt(Bot.MIND_SIZE);
		// здоровье: и около порогов (деление 150, смерть), и большое
		b.health = r.nextInt(4) == 0 ? r.nextInt(-20, 200) : r.nextInt(0, 1500);
		b.mineral = r.nextInt(3) == 0 ? r.nextInt(0, 120) : r.nextInt(0, 1000);
		b.direction = r.nextInt(8);
		b.c_red = r.nextInt(256);
		b.c_green = r.nextInt(256);
		b.c_blue = r.nextInt(256);
		for (int i = 0; i < Bot.MIND_SIZE; i++)
			b.mind[i] = (byte) r.nextInt(Bot.MIND_SIZE);
	}

	/** Полное состояние мира текстом (для понятного сообщения при расхождении). */
	private static String describe(World world)
	{
		StringBuilder sb = new StringBuilder();
		for (int y = 0; y < world.height; y++)
		{
			for (int x = 0; x < world.width; x++)
			{
				Bot b = world.matrix[x][y];
				if (b == null)
					continue;
				sb.append('[').append(x).append(',').append(y).append("] pos=").append(b.x).append(',').append(b.y)
						.append(" alive=").append(b.alive).append(" hp=").append(b.health).append(" min=")
						.append(b.mineral).append(" adr=").append(b.adr).append(" dir=").append(b.direction)
						.append(" rgb=").append(b.c_red).append('/').append(b.c_green).append('/').append(b.c_blue)
						.append(" prev=").append(link(b.mprev)).append(" next=").append(link(b.mnext))
						.append(" last=").append(b.lastStepGeneration).append(" org=").append(b.organicSince)
						.append(" mind=");
				for (byte g : b.mind)
					sb.append(g).append(' ');
				sb.append('\n');
			}
		}
		return sb.toString();
	}

	private static String link(Bot b)
	{
		return b == null ? "-" : b.x + "," + b.y;
	}
}
