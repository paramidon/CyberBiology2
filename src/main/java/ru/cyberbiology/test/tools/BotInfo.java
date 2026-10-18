package ru.cyberbiology.test.tools;

import ru.cyberbiology.test.Bot;
import ru.cyberbiology.test.Cells;
import ru.cyberbiology.test.prototype.gene.IBotGeneController;
import ru.cyberbiology.test.view.AbstractView;

/**
 * Неизменяемый снимок бота для инспектора: снимается в потоке мира, показывается в EDT.
 * Расшифровка генома тоже готовится здесь ({@link #genomeRows}), по строке на ячейку.
 *
 * @param prevX,prevY координаты предыдущей клетки многоклеточного или -1
 * @param nextX,nextY координаты следующей клетки многоклеточного или -1
 * @param rgb         цвет клетки по формуле базового вида (образец рядом с числами)
 */
public record BotInfo(int x, int y, int alive, int health, int mineral, int direction,
	int red, int green, int blue, int rgb, int adr,
	int prevX, int prevY, int nextX, int nextY, String[] genomeRows)
{
	/** Подписи направлений 0..7 (см. {@code Bot.xFromVektorA}) */
	private static final String[] DIRECTIONS = {"↖", "↑", "↗", "→", "↘", "↓", "↙", "←"};

	/** Снимок бота. Вызывать в потоке мира. */
	public static BotInfo capture(Bot bot)
	{
		return capture(bot.getWorld().getCells(), bot.cell());
	}

	/** Снимок бота в клетке c (клетка не пустая). Вызывать в потоке мира. */
	public static BotInfo capture(Cells s, int c)
	{
		int prev = s.mprev[c], next = s.mnext[c];
		int alive = s.alive[c];
		return new BotInfo(s.xOf(c), s.yOf(c), alive, s.health[c], s.mineral[c], s.direction[c],
			s.red[c], s.green[c], s.blue[c],
			AbstractView.botColor(s.red[c], s.green[c], s.blue[c], s.health[c], s.mineral[c]),
			s.adr[c],
			prev < 0 ? -1 : s.xOf(prev), prev < 0 ? -1 : s.yOf(prev),
			next < 0 ? -1 : s.xOf(next), next < 0 ? -1 : s.yOf(next),
			alive == Bot.LV_ALIVE ? decodeGenome(s.genome(c)) : new String[0]);
	}

	/** Расшифровка всего генома: по строке на ячейку, см. {@link #describeCell} */
	public static String[] decodeGenome(byte[] genome)
	{
		String[] rows = new String[Bot.MIND_SIZE];
		for (int i = 0; i < rows.length; i++)
			rows[i] = describeCell(genome, i);
		return rows;
	}

	/**
	 * Строка для ячейки генома: «номер ячейки: значение  описание». Значение, для которого нет команды, -
	 * безусловный переход: «переход +N» (адрес команды увеличивается на N).
	 */
	public static String describeCell(byte[] genome, int index)
	{
		int command = genome[index];
		IBotGeneController controller = Bot.getGeneController(command);
		String text;
		if (controller != null)
			text = controller.getDescription(null, index).trim().replaceAll("\\s+", " ");
		else if (command >= 0)
			text = "переход +" + command;
		else
			text = "неверное значение " + command;
		return String.format("%2d: %2d  %s", index, command, text);
	}

	public static String stateName(int alive)
	{
		return switch (alive)
		{
			case Bot.LV_ALIVE -> "живой бот";
			case Bot.LV_ORGANIC_SINK -> "органика (тонет)";
			case Bot.LV_ORGANIC_HOLD -> "органика (лежит)";
			default -> "пусто";
		};
	}

	public static String directionName(int direction)
	{
		return direction >= 0 && direction < DIRECTIONS.length ? direction + " " + DIRECTIONS[direction] : String.valueOf(direction);
	}

	/** Текст верхней части панели осмотра (без генома) */
	public String summary()
	{
		StringBuilder sb = new StringBuilder();
		sb.append("Клетка: ").append(x).append(", ").append(y).append('\n');
		sb.append("Состояние: ").append(stateName(alive)).append('\n');
		if (alive == Bot.LV_ALIVE)
		{
			sb.append("Энергия: ").append(health).append("   Минералы: ").append(mineral).append('\n');
			sb.append("Направление: ").append(directionName(direction)).append('\n');
			sb.append("Цвет R/G/B: ").append(red).append(" / ").append(green).append(" / ").append(blue).append('\n');
			sb.append("Многоклеточный: ").append(chainText()).append('\n');
			sb.append("Команда (adr): ").append(adr);
		} else
		{
			sb.append("Органика тонет вниз, пока не упрется;\nботы могут ее съесть.");
		}
		return sb.toString();
	}

	private String chainText()
	{
		if (prevX < 0 && nextX < 0)
			return "нет";
		StringBuilder sb = new StringBuilder();
		if (prevX >= 0)
			sb.append("пред. (").append(prevX).append(", ").append(prevY).append(')');
		if (nextX >= 0)
		{
			if (sb.length() > 0)
				sb.append(", ");
			sb.append("след. (").append(nextX).append(", ").append(nextY).append(')');
		}
		return sb.toString();
	}
}
