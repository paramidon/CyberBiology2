package ru.cyberbiology.test.tools;

import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;

import ru.cyberbiology.test.Bot;

/** Встроенные геномы для инструмента «Бот». Номера команд - как в {@code Bot.geneController}. */
public final class GenomePresets
{
	private GenomePresets()
	{
	}

	/** Фотосинтез */
	private static final int PHOTOSYNTHESIS = 25;
	/** Сменить направление относительно (параметр - на сколько) */
	private static final int TURN_RELATIVE = 23;
	/** Шаг в относительном направлении (параметр - направление; переходы по результату: 2 пусто, 3 стена, 4 органика, 5 бот, 6 родня) */
	private static final int STEP_RELATIVE = 26;
	/** Съесть в относительном направлении (параметр - направление; переходы: 2 пусто, 3 стена, 4 органика, 5 бот) */
	private static final int EAT_RELATIVE = 28;

	/** «Адам»: весь геном - фотосинтез, как у {@code World.generateAdam}. */
	public static final GenomePreset ADAM = new GenomePreset("Адам", r -> adam());

	/** «Хищник»: ест то, что перед ним; если пусто - шагает вперед; у стены поворачивает. */
	public static final GenomePreset PREDATOR = new GenomePreset("Хищник", r -> predator());

	/** «Случайный»: 64 случайные команды 0..63 (свои для каждой клетки). */
	public static final GenomePreset RANDOM = new GenomePreset("Случайный", GenomePresets::random);

	/** Встроенные наборы в порядке показа в списке (без «Из буфера» - он зависит от палитры). */
	public static List<GenomePreset> builtIn()
	{
		return List.of(ADAM, PREDATOR, RANDOM);
	}

	public static byte[] adam()
	{
		byte[] g = new byte[Bot.MIND_SIZE];
		Arrays.fill(g, (byte) PHOTOSYNTHESIS);
		return g;
	}

	/**
	 * Цикл «съесть - шагнуть». Переходы после команды отсчитываются от ее адреса и берутся из ячейки
	 * {@code адрес + результат} (см. {@code Bot.botIndirectIncCmdAddress}), адрес по кругу (64 -> 0).
	 * <pre>
	 *  0: 28  съесть вперед        результаты: 2 пусто -> 6 (шагнуть), 3 стена -> 62 (повернуть),
	 *  1: 0   направление - вперед             4 органика и 5 бот -> 0 (есть дальше)
	 *  2..5   переходы
	 *  6: 26  шагнуть вперед       результаты: 2 пусто (шагнул) -> 0, 3 стена -> 62, 4 органика -> 0,
	 *  7: 0                                    5 бот -> 0, 6 родня -> 62
	 *  8..12  переходы
	 * 62: 23  повернуть на 1 и дальше (адрес 64 = 0)
	 * 63: 1
	 * </pre>
	 * Остальные ячейки - фотосинтез (их достигает только мутация).
	 */
	public static byte[] predator()
	{
		byte[] g = adam();
		g[0] = EAT_RELATIVE;
		g[1] = 0;
		g[2] = 6;   // пусто -> адрес 6
		g[3] = 62;  // стена -> адрес 62
		g[4] = 0;   // органика -> остаться (съесть следующую)
		g[5] = 0;   // бот -> остаться
		g[6] = STEP_RELATIVE;
		g[7] = 0;
		g[8] = 58;  // 6 + 58 = 64 -> адрес 0
		g[9] = 56;  // 6 + 56 = 62
		g[10] = 58;
		g[11] = 58;
		g[12] = 56;
		g[62] = TURN_RELATIVE;
		g[63] = 1;
		return g;
	}

	public static byte[] random(SplittableRandom random)
	{
		byte[] g = new byte[Bot.MIND_SIZE];
		for (int i = 0; i < g.length; i++)
			g[i] = (byte) random.nextInt(Bot.MIND_SIZE);
		return g;
	}
}
