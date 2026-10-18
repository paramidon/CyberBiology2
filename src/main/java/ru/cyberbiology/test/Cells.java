package ru.cyberbiology.test;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.SplittableRandom;

/**
 * T14: мир в плоских массивах («структура массивов») вместо объектов {@code Bot} в матрице.
 *
 * Клетка (x, y) - номер {@code c = y * width + x}: мир обходится по строкам, поэтому данные читаются подряд.
 * {@link #alive}: 0 - клетка пуста (прежний {@code Bot.LV_FREE}, «место свободно»), иначе состояние бота;
 * остальные массивы в пустой клетке ничего не значат. Геном клетки c - {@code mind[c * 64 .. c * 64 + 63]}.
 * Связи многоклеточного - номера клеток соседей по цепочке ({@code -1} - нет связи).
 *
 * Здесь же правила (бывший код {@code Bot.step} и команд генома): все они работают с номером клетки.
 * Ход делает «текущий бот» ({@link #cur}, {@link #curX}, {@link #curY}); переместиться за ход может только он сам
 * (шаг, тонущая органика), поэтому {@link #moveBot} обновляет эти поля. Порядок действий и обращений к генератору
 * случайных чисел тот же, что был у объектов: от него зависит мир ({@code GoldenHashTest}, {@code DeterminismTest}).
 *
 * Перемещение бота - это копирование данных клетки и очистка старой. Звенья многоклеточного не перемещаются
 * (шагают только одноклеточные, у органики связей нет), поэтому номера клеток в связях остаются верными.
 *
 * Читать и менять массивы можно только в потоке мира (или в мире без запущенного потока).
 */
public final class Cells
{
	/** Объем генома (как {@link Bot#MIND_SIZE}): геном клетки c - mind[c * MIND_SIZE ..] */
	public static final int MIND_SIZE = Bot.MIND_SIZE;
	private static final int MIND = MIND_SIZE;
	private static final int ALIVE = Bot.LV_ALIVE;
	private static final int SINK = Bot.LV_ORGANIC_SINK;
	private static final int HOLD = Bot.LV_ORGANIC_HOLD;
	/** чтение генома блоками по 8 байт (для быстрого сравнения геномов) */
	private static final VarHandle MIND_LONG = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.nativeOrder());

	public final int width;
	public final int height;
	/** число клеток, width * height */
	public final int size;

	/** 0 - пусто, иначе {@link Bot#LV_ORGANIC_HOLD}, {@link Bot#LV_ORGANIC_SINK} или {@link Bot#LV_ALIVE} */
	public final byte[] alive;
	public final int[] health;
	public final int[] mineral;
	public final int[] red;
	public final int[] green;
	public final int[] blue;
	/** указатель текущей команды 0..63 */
	public final byte[] adr;
	/** направление 0..7 */
	public final byte[] direction;
	/** геномы: по {@link Bot#MIND_SIZE} байт на клетку */
	public final byte[] mind;
	/** клетка предыдущего звена многоклеточного или -1 */
	public final int[] mprev;
	/** клетка следующего звена многоклеточного или -1 */
	public final int[] mnext;
	/** поколение, в котором бот последний раз ходил (чтобы бот, сместившийся вниз/вправо, не ходил дважды) */
	public final int[] lastStep;
	/** поколение, в котором бот стал органикой (T8), -1 - не известно или не органика */
	public final int[] organicSince;
	/** уникальный номер бота (вместо прежнего «тот же объект»): фасад {@link Bot}, очередь исчезновения органики */
	public final int[] serial;

	final World world;

	/** текущий бот хода и его координаты */
	int cur;
	int curX;
	int curY;

	Cells(World world, int width, int height)
	{
		this.world = world;
		this.width = width;
		this.height = height;
		this.size = width * height;
		alive = new byte[size];
		health = new int[size];
		mineral = new int[size];
		red = new int[size];
		green = new int[size];
		blue = new int[size];
		adr = new byte[size];
		direction = new byte[size];
		mind = new byte[size * MIND];
		mprev = new int[size];
		mnext = new int[size];
		lastStep = new int[size];
		organicSince = new int[size];
		serial = new int[size];
		Arrays.fill(mprev, -1);
		Arrays.fill(mnext, -1);
		Arrays.fill(lastStep, -1);
		Arrays.fill(organicSince, -1);
	}

	// ============================== доступ ==============================

	public int index(int x, int y)
	{
		return y * width + x;
	}

	public int xOf(int c)
	{
		return c % width;
	}

	public int yOf(int c)
	{
		return c / width;
	}

	public boolean inside(int x, int y)
	{
		return x >= 0 && y >= 0 && x < width && y < height;
	}

	public boolean isEmpty(int c)
	{
		return alive[c] == 0;
	}

	/** Копия генома клетки */
	public byte[] genome(int c)
	{
		return Arrays.copyOfRange(mind, c * MIND, c * MIND + MIND);
	}

	/** Записывает геном в клетку (64 байта, без проверки значений) */
	public void setGenome(int c, byte[] genome)
	{
		System.arraycopy(genome, 0, mind, c * MIND, MIND);
	}

	/**
	 * Ставит в клетку нового бота с умолчаниями прежнего конструктора {@code new Bot(world)}: живой, направление 2,
	 * энергия 5, остальное 0, геном из нулей, без связей. Если клетка была занята, прежний бот исчезает
	 * (его связи с соседями снимаются). Возвращает номер клетки.
	 */
	public int spawn(int x, int y)
	{
		int c = index(x, y);
		if (alive[c] != 0)
			unlink(c);
		alive[c] = ALIVE;
		health[c] = 5;
		mineral[c] = 0;
		red[c] = 0;
		green[c] = 0;
		blue[c] = 0;
		adr[c] = 0;
		direction[c] = 2;
		Arrays.fill(mind, c * MIND, c * MIND + MIND, (byte) 0);
		mprev[c] = -1;
		mnext[c] = -1;
		lastStep[c] = -1;
		organicSince[c] = -1;
		serial[c] = world.newSerial();
		return c;
	}

	/** Связывает два звена многоклеточного: {@code next} идет следом за {@code prev} */
	public void link(int prev, int next)
	{
		mnext[prev] = next;
		mprev[next] = prev;
	}

	/** 0 - нет, 1 - есть MPREV, 2 - есть MNEXT, 3 есть MPREV и MNEXT */
	public int isMulti(int c)
	{
		int a = 0;
		if (mprev[c] >= 0)
			a = 1;
		if (mnext[c] >= 0)
			a = a + 2;
		return a;
	}

	/** Делает бота c текущим (для фасада {@link Bot}) */
	void select(int c)
	{
		cur = c;
		curX = c % width;
		curY = c / width;
	}

	// ====================================================================
	// =========== главная функция жизнедеятельности бота  ================
	// ====================================================================

	/**
	 * Ход бота в клетке c = (x, y). Органика тонет, живой бот выполняет до 16 команд генома, затем делит
	 * энергию и минералы по цепочке, делится, платит за ход, умирает или копит минералы.
	 * @return клетка, в которой бот оказался после хода
	 */
	int step(int c, int x, int y)
	{
		cur = c;
		curX = x;
		curY = y;
		if (alive[c] != ALIVE)
		{
			// T8: органика, которая во что-то упёрлась (дно, органика, бот), засыпает (LV_ORGANIC_HOLD):
			// мир такую больше не обходит, пока клетка под ней не освободится (cellEmptied)
			if (!sink() && alive[cur] == SINK && world.params.organicHold)
			{
				alive[cur] = HOLD;
				world.holdUsed = true;
			}
			return cur; // Это труп - выходим!
		}

		final WorldParams p = world.params; // параметры мира: читаем один раз за ход
		final boolean fixed = world.fixedRules; // набор команд зависит от флага исправлений

		for (int cyc = 0; cyc < MIND / 4; cyc++)
		{
			if (runCommand(mind[cur * MIND + adr[cur]], fixed)) // выполняем текущую команду
				break; // команда завершающая - ход окончен
		}

		// перед выходом: распределить энергию и минералы по многоклеточной цепочке,
		// проверить энергию - возможно, пора умереть или породить потомка
		final int me = cur;
		if (alive[me] == ALIVE)
		{
			int a = isMulti(me);
			if (a == 3)
			{ // бот находится внутри цепочки
				int pb = mprev[me];
				int nb = mnext[me];
				int m = mineral[me] + mineral[nb] + mineral[pb]; // делим минералы поровну
				m = m / 3;
				mineral[me] = m;
				mineral[nb] = m;
				mineral[pb] = m;
				// энергию делим поровну, только если соседи не крайние: крайним нужна энергия для роста цепочки
				int apb = isMulti(pb);
				int anb = isMulti(nb);
				if ((anb == 3) && (apb == 3))
				{
					int h = health[me] + health[nb] + health[pb];
					h = h / 3;
					health[me] = h;
					health[nb] = h;
					health[pb] = h;
				}
			}
			if (a == 1)
			{ // бот крайний и имеет предыдущего: если тот не крайний, энергия в пользу текущего
				int pb = mprev[me];
				if (isMulti(pb) == 3)
				{
					int h = health[me] + health[pb];
					h = h / 4;
					health[me] = h * 3;
					health[pb] = h;
				}
			}
			if (a == 2)
			{ // бот крайний и имеет следующего
				int nb = mnext[me];
				if (isMulti(nb) == 3)
				{
					int h = health[me] + health[nb];
					h = h / 4;
					health[me] = h * 3;
					health[nb] = h;
				}
			}
			if (health[me] > p.divisionThreshold)
			{ // энергии больше порога - плодим нового бота
				if ((a == 1) || (a == 2))
					botMulti(); // крайний в цепочке: потомок входит в цепочку
				else
					botDouble(); // свободный или внутри цепочки: потомок свободный
			}
			health[me] = health[me] - p.stepCost; // каждый ход отнимает энергию
			if (health[me] < 1)
			{
				bot2Organic(me); // время умирать, превращаясь в органику
				return me;
			}
			// в нижних зонах бот копит минералы, но не больше предела
			if (curY > height / p.mineralBand1Den * p.mineralBand1Num)
			{
				int mn = mineral[me] + p.mineralGain;
				if (curY > height / p.mineralBand2Den * p.mineralBand2Num) { mn = mn + p.mineralGain; }
				if (curY > height / p.mineralBand3Den * p.mineralBand3Num) { mn = mn + p.mineralGain; }
				if (mn > p.mineralCap) { mn = p.mineralCap; }
				mineral[me] = mn;
			}
		}
		return me;
	}

	/**
	 * Выполняет одну команду генома текущего бота ({@code switch} T13). Поведение то же, что у классов gene/*
	 * (их {@code onGene} - эталон в {@code BotDispatchTest}).
	 *
	 * @param command текущая команда (mind[adr])
	 * @param fixed   {@link World#fixedRules}: команды 31 и 49 есть только с исправлениями T7
	 * @return true - команда завершающая, ход бота окончен
	 */
	boolean runCommand(int command, boolean fixed)
	{
		switch (command)
		{
			case 23: { // сменить направление относительно
				int newdrct = direction[cur] + botGetParam() % 8;
				if (newdrct >= 8) {
					newdrct = newdrct - 8;
				}
				direction[cur] = (byte) newdrct;
				botIncCommandAddress(2);
				return false;
			}
			case 24: // сменить направление абсолютно
				direction[cur] = (byte) (botGetParam() % 8);
				botIncCommandAddress(2);
				return false;
			case 25: // фотосинтез
				botEatSun();
				botIncCommandAddress(1);
				return true;
			case 26: // шаг в относительном направлении (перемещаются только одноклеточные)
			case 27: // шаг в абсолютном направлении
				if (isMulti(cur) == 0) {
					// смещение условного перехода 2-пусто  3-стена  4-органика 5-бот 6-родня (адрес - уже в новой клетке)
					botIndirectIncCmdAddress(botMove(botGetParam() % 8, command == 26 ? 0 : 1));
				} else {
					botIncCommandAddress(2);
				}
				return true;
			case 28: // съесть в относительном направлении
				botIndirectIncCmdAddress(botEat(botGetParam() % 8, 0));
				return true;
			case 29: // съесть в абсолютном направлении
				botIndirectIncCmdAddress(botEat(botGetParam() % 8, 1));
				return true;
			case 30: // посмотреть в относительном направлении
				botIndirectIncCmdAddress(botSeeBots(botGetParam() % 8, 0));
				return false;
			case 31: // посмотреть в абсолютном направлении (T7)
				if (!fixed) break; // по старым правилам команды нет: безусловный переход
				botIndirectIncCmdAddress(botSeeBots(botGetParam() % 8, 1));
				return false;
			case 32: case 42: // поделиться в относительном направлении
				botIndirectIncCmdAddress(botCare(botGetParam() % 8, 0));
				return false;
			case 33: case 50: // поделиться в абсолютном направлении
				botIndirectIncCmdAddress(botCare(botGetParam() % 8, 1));
				return false;
			case 34: case 51: // отдать в относительном направлении
				botIndirectIncCmdAddress(botGive(botGetParam() % 8, 0));
				return false;
			case 35: case 52: // отдать в абсолютном направлении
				botIndirectIncCmdAddress(botGive(botGetParam() % 8, 1));
				return false;
			case 36: // выровняться по горизонтали: кидаем монетку
				direction[cur] = (byte) (world.getRandom().nextBoolean() ? 3 : 7);
				botIncCommandAddress(1);
				return false;
			case 37: { // какой мой уровень: параметр 0..63 переводится в 0..высота мира
				int param = botGetParam() * height / MIND;
				botIndirectIncCmdAddress(curY < param ? 2 : 3);
				return false;
			}
			case 38: { // какое моё здоровье: параметр 0..63 переводится в 0..984
				int param = botGetParam() * 1000 / MIND;
				botIndirectIncCmdAddress(health[cur] < param ? 2 : 3);
				return false;
			}
			case 39: { // сколько минералов
				int param = botGetParam() * 1000 / MIND;
				botIndirectIncCmdAddress(mineral[cur] < param ? 2 : 3);
				return false;
			}
			case 40: // многоклеточность: внутри цепочки потомок свободный, иначе приклеен к предку
				if (isMulti(cur) == 3) {
					botDouble();
				} else {
					botMulti();
				}
				botIncCommandAddress(1);
				return true;
			case 41: { // деление: свободный или внутри цепочки - потомок свободный, крайний - приклеен
				int a = isMulti(cur);
				if ((a == 0) || (a == 3)) {
					botDouble();
				} else {
					botMulti();
				}
				botIncCommandAddress(1);
				return true;
			}
			case 43: // окружен ли бот: 1 - окружен, 2 - нет
				botIndirectIncCmdAddress(fullAroud());
				return false;
			case 44: // приход энергии есть?
				botIndirectIncCmdAddress(isHealthGrow());
				return false;
			case 45: { // минералы прибавляются? - та же граница, что у накопления минералов в конце хода
				final WorldParams p = world.params;
				botIndirectIncCmdAddress(curY > height / p.mineralBand1Den * p.mineralBand1Num ? 1 : 2);
				return false;
			}
			case 46: { // многоклеточный ли я: 1 - свободный, 2 - с краю цепочки, 3 - внутри
				int mu = isMulti(cur);
				botIndirectIncCmdAddress(mu == 0 ? 1 : (mu == 3 ? 3 : 2));
				return false;
			}
			case 47: // преобразовать минералы в энергию
				botMineral2Energy();
				botIncCommandAddress(1);
				return true;
			case 48: { // мутировать: меняются два случайных байта генома
				SplittableRandom random = world.getRandom();
				int base = cur * MIND;
				byte ma = (byte) random.nextInt(MIND);  // 0..63
				byte mc = (byte) random.nextInt(MIND);  // 0..63
				mind[base + ma] = mc;
				ma = (byte) random.nextInt(MIND);  // 0..63
				mc = (byte) random.nextInt(MIND);  // 0..63
				mind[base + ma] = mc;
				botIncCommandAddress(1);
				return true;
			}
			case 49: // генная атака (T7)
				if (!fixed) break; // по старым правилам команды нет: безусловный переход
				botGenAttack();
				botIncCommandAddress(1);
				return true;
			default:
				break;
		}
		// команды с таким номером нет: безусловный переход, прибавляем к указателю текущей команды значение команды
		botIncCommandAddress(command);
		return true;
	}

	/**
	 * Органика тонет на одну клетку вниз, если там пусто (то же, что {@code botMove(5, 1) == 2}, но без
	 * сравнения геномов с живым ботом снизу).
	 * @return true - органика сдвинулась
	 */
	boolean sink()
	{
		int yt = curY + 1;
		if (yt < height) {
			int t = cur + width;
			if (alive[t] == 0) {
				moveBot(t, curX, yt);
				return true;
			}
		}
		return false;
	}

	// ============================== координаты ==============================

	/** X-координата клетки рядом с текущим ботом по относительному направлению n */
	int xFromVektorR(int n)
	{
		int xt = curX;
		n = n + direction[cur];
		if (n >= 8) {
			n = n - 8;
		}
		if (n == 0 || n == 6 || n == 7) {
			xt = xt - 1;
			if (xt == -1) {
				xt = width - 1;
			}
		} else if (n == 2 || n == 3 || n == 4) {
			xt = xt + 1;
			if (xt == width) {
				xt = 0;
			}
		}
		return xt;
	}

	/** X-координата клетки рядом с текущим ботом по абсолютному направлению n */
	int xFromVektorA(int n)
	{
		int xt = curX;
		if (n == 0 || n == 6 || n == 7) {
			xt = xt - 1;
			if (xt == -1) {
				xt = width - 1;
			}
		} else if (n == 2 || n == 3 || n == 4) {
			xt = xt + 1;
			if (xt == width) {
				xt = 0;
			}
		}
		return xt;
	}

	/** Y-координата клетки рядом с текущим ботом по относительному направлению n */
	int yFromVektorR(int n)
	{
		int yt = curY;
		n = n + direction[cur];
		if (n >= 8) {
			n = n - 8;
		}
		if (n == 0 || n == 1 || n == 2) {
			yt = yt - 1;
		} else if (n == 4 || n == 5 || n == 6) {
			yt = yt + 1;
		}
		return yt;
	}

	/** Y-координата клетки рядом с текущим ботом по абсолютному направлению n */
	int yFromVektorA(int n)
	{
		int yt = curY;
		if (n == 0 || n == 1 || n == 2) {
			yt = yt - 1;
		} else if (n == 4 || n == 5 || n == 6) {
			yt = yt + 1;
		}
		return yt;
	}

	/** окружен ли бот: 1 - окружен, 2 - нет */
	int fullAroud()
	{
		for (int i = 0; i < 8; i++) {
			int xt = xFromVektorR(i);
			int yt = yFromVektorR(i);
			if ((yt >= 0) && (yt < height)) {
				if (alive[yt * width + xt] == 0) {
					return 2;
				}
			}
		}
		return 1;
	}

	/** свободная клетка вокруг бота (начиная спереди, по кругу): номер направления или 8, если свободных нет */
	int findEmptyDirection()
	{
		for (int i = 0; i < 8; i++) {
			int xt = xFromVektorR(i);
			int yt = yFromVektorR(i);
			if ((yt >= 0) && (yt < height)) {
				if (alive[yt * width + xt] == 0) {
					return i;
				}
			}
		}
		return 8;
	}

	// ============================== адрес команды ==============================

	/** число из генома, следующее за выполняемой командой */
	int botGetParam()
	{
		int paramadr = adr[cur] + 1;
		if (paramadr >= MIND) {
			paramadr = paramadr - MIND;
		}
		return mind[cur * MIND + paramadr];
	}

	/** увеличение адреса команды на a */
	void botIncCommandAddress(int a)
	{
		int paramadr = adr[cur] + a;
		if (paramadr >= MIND) {
			paramadr = paramadr - MIND;
		}
		adr[cur] = (byte) paramadr;
	}

	/** косвенное увеличение адреса команды: a - смещение до команды, которая станет смещением */
	void botIndirectIncCmdAddress(int a)
	{
		int paramadr = adr[cur] + a;
		if (paramadr >= MIND) {
			paramadr = paramadr - MIND;
		}
		int bias = mind[cur * MIND + paramadr];
		botIncCommandAddress(bias);
	}

	// ============================== жизнь и смерть ==============================

	/** превращение бота в органику */
	void bot2Organic(int c)
	{
		alive[c] = SINK;      // бот - органика
		world.organicBorn(c); // T8: запомнить момент появления (для исчезновения органики)
		unlink(c);            // удаление бота из многоклеточной цепочки
	}

	/** снимает связи бота c с соседями по цепочке */
	private void unlink(int c)
	{
		int p = mprev[c];
		int n = mnext[c];
		if (p >= 0) { mnext[p] = -1; }
		if (n >= 0) { mprev[n] = -1; }
		mprev[c] = -1;
		mnext[c] = -1;
	}

	/** перемещает текущего бота в пустую клетку t = (xt, yt) без проверок */
	void moveBot(int t, int xt, int yt)
	{
		int f = cur;
		alive[t] = alive[f];
		health[t] = health[f];
		mineral[t] = mineral[f];
		red[t] = red[f];
		green[t] = green[f];
		blue[t] = blue[f];
		adr[t] = adr[f];
		direction[t] = direction[f];
		System.arraycopy(mind, f * MIND, mind, t * MIND, MIND);
		int p = mprev[f];
		int n = mnext[f];
		mprev[t] = p;
		mnext[t] = n;
		if (p >= 0) { mnext[p] = t; } // звенья цепочки не шагают, но связи пусть остаются верными в любом случае
		if (n >= 0) { mprev[n] = t; }
		lastStep[t] = lastStep[f];
		organicSince[t] = organicSince[f];
		serial[t] = serial[f];
		alive[f] = 0;
		mprev[f] = -1;
		mnext[f] = -1;
		cellEmptied(f); // T8: разбудить органику над освободившейся клеткой
		cur = t;
		curX = xt;
		curY = yt;
	}

	/** удаление бота из клетки c (связи с соседями по цепочке снимаются) */
	public void deleteBot(int c)
	{
		unlink(c);
		alive[c] = 0;
		cellEmptied(c); // T8: разбудить органику над освободившейся клеткой
	}

	/**
	 * Клетка c освободилась: если над ней лежит органика, она снова начинает тонуть.
	 * Вызывается из каждого места, которое освобождает клетку (moveBot, deleteBot).
	 */
	void cellEmptied(int c)
	{
		if (c >= width)
		{
			int above = c - width;
			if (alive[above] == HOLD)
				alive[above] = SINK;
		}
	}

	// ============================== команды ==============================

	/** фотосинтез: энергия солнца зависит от глубины и минералов бота */
	void botEatSun()
	{
		int c = cur;
		int t;
		if (mineral[c] < 100) {
			t = 0;
		} else if (mineral[c] < 400) {
			t = 1;
		} else {
			t = 2;
		}
		int a = 0;
		if (mprev[c] >= 0) {
			a = a + 4;
		}
		if (mnext[c] >= 0) {
			a = a + 4;
		}
		WorldParams p = world.params;
		int sun = p.sunBase - (p.sunSlope * curY / height);
		if (world.sunScale != 1.0) sun = (int) Math.round(sun * world.sunScale); // сезоны (T10); без сезонов - целая арифметика как раньше
		int hlt = a + sun + t;
		if (hlt > 0) {
			health[c] = health[c] + hlt; // прибавляем полученную энергию
			goGreen(hlt);                // бот от этого зеленеет
		}
	}

	/** преобразование минералов в энергию */
	void botMineral2Energy()
	{
		int c = cur;
		WorldParams p = world.params;
		int max = p.mineralToEnergyMax;
		if (mineral[c] > max) {   // максимальное количество минералов, которые можно преобразовать за раз
			mineral[c] = mineral[c] - max;
			health[c] = health[c] + p.mineralToEnergyRate * max;
			goBlue(max);  // бот от этого синеет
		} else {  // все минералы переходят в энергию
			goBlue(mineral[c]);
			health[c] = health[c] + p.mineralToEnergyRate * mineral[c];
			mineral[c] = 0;
		}
	}

	/**
	 * перемещение текущего бота
	 * @param ra 0 - относительное направление, 1 - абсолютное
	 * @return 2-пусто 3-стена 4-органика 5-бот 6-родня
	 */
	int botMove(int dir, int ra)
	{
		int xt;
		int yt;
		if (ra == 0) {
			xt = xFromVektorR(dir);
			yt = yFromVektorR(dir);
		} else {
			xt = xFromVektorA(dir);
			yt = yFromVektorA(dir);
		}
		if ((yt < 0) || (yt >= height)) {  // стена
			return 3;
		}
		int t = yt * width + xt;
		if (alive[t] == 0) {  // клетка пустая - перемещаем бота
			moveBot(t, xt, yt);
			return 2;
		}
		if (alive[t] <= SINK) { // органика
			return 4;
		}
		if (isRelative(cur, t) == 1) {  // родня
			return 6;
		}
		return 5; // какой-то бот
	}

	/**
	 * скушать другого бота или органику
	 * @return пусто - 2  стена - 3  органика - 4  бот - 5
	 */
	int botEat(int dir, int ra)
	{
		final int c = cur;
		WorldParams p = world.params;
		health[c] = health[c] - p.eatCost; // бот теряет энергию в независимости от результата
		if (world.fixedRules && health[c] < 0) { health[c] = 0; } // исправление T7: здоровье не уходит ниже нуля
		int xt;
		int yt;
		if (ra == 0) {
			xt = xFromVektorR(dir);
			yt = yFromVektorR(dir);
		} else {
			xt = xFromVektorA(dir);
			yt = yFromVektorA(dir);
		}
		if ((yt < 0) || (yt >= height)) {  // стена
			return 3;
		}
		int t = yt * width + xt;
		if (alive[t] == 0) {  // пусто
			return 2;
		}
		else if (alive[t] <= SINK) {   // органика
			deleteBot(t);
			health[c] = health[c] + p.organicEnergy;
			goRed(p.organicEnergy);    // бот покраснел
			return 4;
		}
		//--------- впереди живой бот -------------------
		int min0 = mineral[c];  // минералы у бота
		int min1 = mineral[t];  // минералы у потенциального обеда
		int hl = health[t];     // энергия у потенциального обеда
		if (min0 >= min1) { // у бота минералов больше: стесал свои зубы о панцирь жертвы
			mineral[c] = min0 - min1;
			deleteBot(t);
			int cl = p.preyEnergy + (hl / 2);
			health[c] = health[c] + cl;
			goRed(cl);
			return 5;
		}
		// у жертвы минералов больше
		mineral[c] = 0; // бот израсходовал все свои минералы на преодоление защиты
		min1 = min1 - min0;
		// исправление T7: минералы жертвы вычитаются один раз (прежний код вычитал второй раз)
		mineral[t] = world.fixedRules ? min1 : min1 - min0;
		// если здоровья в 2 раза больше, чем минералов у жертвы, то здоровьем проламываем минералы
		if (health[c] >= 2 * min1) {
			deleteBot(t);
			int cl = p.preyEnergy + (hl / 2) - 2 * min1;
			health[c] = health[c] + cl;
			if (cl < 0) { cl = 0; } // энергия не должна быть отрицательной (для цвета)
			goRed(cl);
			return 5;
		}
		// здоровья меньше, чем (минералов у жертвы)*2: бот погибает от жертвы
		int victimLeft = min1 - (health[c] / 2);
		// исправление T7: минералы жертвы не становятся отрицательными
		mineral[t] = world.fixedRules ? Math.max(victimLeft, 0) : victimLeft;
		health[c] = 0;
		return 5;
	}

	/**
	 * посмотреть
	 * @return пусто - 2  стена - 3  органика - 4  бот - 5  родня - 6
	 */
	int botSeeBots(int dir, int ra)
	{
		int xt;
		int yt;
		if (ra == 0) {
			xt = xFromVektorR(dir);
			yt = yFromVektorR(dir);
		} else {
			xt = xFromVektorA(dir);
			yt = yFromVektorA(dir);
		}
		if (yt < 0 || yt >= height) {
			return 3;
		}
		int t = yt * width + xt;
		if (alive[t] == 0) {
			return 2;
		} else if (alive[t] <= SINK) {
			return 4;
		} else if (isRelative(cur, t) == 1) {
			return 6;
		} else {
			return 5;
		}
	}

	/** атака на геном соседа спереди: меняем случайный ген случайным образом */
	void botGenAttack()
	{
		int xt = xFromVektorR(0);
		int yt = yFromVektorR(0);
		if ((yt >= 0) && (yt < height)) {
			int t = yt * width + xt;
			if (alive[t] == ALIVE) { // если там живой бот
				health[cur] = health[cur] - 10; // атакующий теряет на атаку 10 энергии
				if (health[cur] > 0) {          // если он при этом не умер
					byte ma = (byte) world.getRandom().nextInt(MIND);  // 0..63
					byte mc = (byte) world.getRandom().nextInt(MIND);  // 0..63
					mind[t * MIND + ma] = mc;
				}
			}
		}
	}

	/**
	 * поделиться: если у бота больше энергии или минералов, чем у соседа, излишки делятся поровну
	 * @return стена - 3 пусто - 2 органика - 4 удачно - 5
	 */
	int botCare(int dir, int ra)
	{
		int xt;
		int yt;
		if (ra == 0) {
			xt = xFromVektorR(dir);
			yt = yFromVektorR(dir);
		} else {
			xt = xFromVektorA(dir);
			yt = yFromVektorA(dir);
		}
		if (yt < 0 || yt >= height) {
			return 3;
		}
		int t = yt * width + xt;
		if (alive[t] == 0) {
			return 2;
		} else if (alive[t] <= SINK) {
			return 4;
		}
		final int c = cur;
		int hlt0 = health[c];
		int hlt1 = health[t];
		int min0 = mineral[c];
		int min1 = mineral[t];
		if (hlt0 > hlt1) {
			int hlt = (hlt0 - hlt1) / 2;
			health[c] = health[c] - hlt;
			health[t] = health[t] + hlt;
		}
		if (min0 > min1) {
			int min = (min0 - min1) / 2;
			mineral[c] = mineral[c] - min;
			mineral[t] = mineral[t] + min;
		}
		return 5;
	}

	/**
	 * отдать даром четверть энергии и минералов
	 * @return стена - 3 пусто - 2 органика - 4 удачно - 5
	 */
	int botGive(int dir, int ra)
	{
		int xt;
		int yt;
		if (ra == 0) {
			xt = xFromVektorR(dir);
			yt = yFromVektorR(dir);
		} else {
			xt = xFromVektorA(dir);
			yt = yFromVektorA(dir);
		}
		if (yt < 0 || yt >= height) {
			return 3;
		}
		int t = yt * width + xt;
		if (alive[t] == 0) {
			return 2;
		} else if (alive[t] <= SINK) {
			return 4;
		}
		final int c = cur;
		int hlt0 = health[c];  // бот отдает четверть своей энергии
		int hlt = hlt0 / 4;
		health[c] = hlt0 - hlt;
		health[t] = health[t] + hlt;

		int min0 = mineral[c];  // бот отдает четверть своих минералов
		if (min0 > 3) {         // только если их у него не меньше 4
			int min = min0 / 4;
			mineral[c] = min0 - min;
			mineral[t] = mineral[t] + min;
			int cap = world.params.mineralCap;
			if (mineral[t] > cap) {
				mineral[t] = cap;
			}
		}
		return 5;
	}

	/**
	 * Рождение потомка в пустой клетке рядом (общая часть botDouble и botMulti): энергия и минералы пополам,
	 * копия генома с возможной мутацией, цвет предка, случайное направление.
	 * @return клетка потомка или -1 (не хватило энергии или некуда - тогда бот гибнет)
	 */
	private int giveBirth()
	{
		final int c = cur;
		final WorldParams p = world.params;
		health[c] = health[c] - p.divisionCost; // бот затрачивает энергию на создание копии
		if (health[c] <= 0) return -1;          // если не хватило, то пора помирать

		int n = findEmptyDirection();
		if (n == 8) {  // бот окружен - в муках погибает
			health[c] = 0;
			return -1;
		}
		int xt = xFromVektorR(n);
		int yt = yFromVektorR(n);
		int t = yt * width + xt;

		System.arraycopy(mind, c * MIND, mind, t * MIND, MIND);
		SplittableRandom random = world.getRandom();
		if (random.nextDouble() < p.mutationChance) { // мутация одного случайного байта генома
			byte ma = (byte) random.nextInt(MIND);  // 0..63
			byte mc = (byte) random.nextInt(MIND);  // 0..63
			mind[t * MIND + ma] = mc;
		}

		adr[t] = 0;                           // новорожденный начинает с команды 0
		lastStep[t] = world.generation;       // и ходит со следующего поколения
		health[t] = health[c] / 2;            // половина здоровья предка
		health[c] = health[c] / 2;
		mineral[t] = mineral[c] / 2;          // половина минералов предка
		mineral[c] = mineral[c] / 2;
		alive[t] = ALIVE;
		red[t] = red[c];                      // цвет такой же, как у предка
		green[t] = green[c];
		blue[t] = blue[c];
		direction[t] = (byte) random.nextInt(8); // направление случайное
		mprev[t] = -1;
		mnext[t] = -1;
		organicSince[t] = -1;
		serial[t] = world.newSerial();
		return t;
	}

	/** рождение нового (свободного) бота делением */
	void botDouble()
	{
		giveBirth();
	}

	/** рождение новой клетки многоклеточного */
	void botMulti()
	{
		final int c = cur;
		int pbot = mprev[c];
		int nbot = mnext[c];
		if ((pbot >= 0) && (nbot >= 0)) return; // бот уже внутри цепочки
		int t = giveBirth();
		if (t < 0) return;
		if (nbot < 0) { // у предка нет следующего: новорожденный становится следующим
			mnext[c] = t;
			mprev[t] = c;
		} else {        // иначе - предыдущим
			mprev[c] = t;
			mnext[t] = c;
		}
	}

	/** копится ли энергия: 1 - да, 2 - нет */
	int isHealthGrow()
	{
		int c = cur;
		int t;
		if (mineral[c] < 100) {
			t = 0;
		} else if (mineral[c] < 400) {
			t = 1;
		} else {
			t = 2;
		}
		WorldParams p = world.params;
		int sun = (p.sunBase - 1) - (p.sunSlope * curY / height);
		if (world.sunScale != 1.0) sun = (int) Math.round(sun * world.sunScale); // сезоны (T10), как в botEatSun
		int hlt = sun + t; // на 1 меньше, чем в botEatSun (как и раньше: 10 против 11)
		return hlt >= 3 ? 1 : 2;
	}

	/** родственники ли боты в клетках c0 и c1: 0 - нет, 1 - да */
	int isRelative(int c0, int c1)
	{
		if (alive[c1] != ALIVE) {
			return 0;
		}
		// горячее место: сравниваем геном по 8 байт за раз
		int dif = 0;
		final int maxDiff = world.params.kinshipMaxDiff;
		final int a = c0 * MIND;
		final int b = c1 * MIND;
		for (int i = 0; i < MIND; i += 8) {
			long d = (long) MIND_LONG.get(mind, a + i) ^ (long) MIND_LONG.get(mind, b + i);
			if (d != 0) {
				// в младшем бите каждого байта - признак, что байты различаются
				d |= d >>> 4;
				d |= d >>> 2;
				d |= d >>> 1;
				dif += Long.bitCount(d & 0x0101010101010101L);
				if (dif > maxDiff) {
					return 0;
				}
			}
		}
		return 1;
	}

	/** бот зеленеет на num */
	void goGreen(int num)
	{
		final int c = cur;
		int r = red[c];
		int g = green[c] + num;
		int b = blue[c];
		// исправление T7: проверка была "c_green + num > 255" уже после прибавления num (num учитывался дважды)
		if (world.fixedRules ? g > 255 : g + num > 255) {
			g = 255;
		}
		int nm = num / 2;
		r = r - nm; // убавляем красноту
		if (r < 0) {
			b = b + r;
		}
		b = b - nm; // убавляем синеву
		if (b < 0) {
			r = r + b;
		}
		if (r < 0) {
			r = 0;
		}
		if (b < 0) {
			b = 0;
		}
		red[c] = r;
		green[c] = g;
		blue[c] = b;
	}

	/** бот синеет на num */
	void goBlue(int num)
	{
		final int c = cur;
		int r = red[c];
		int g = green[c];
		int b = blue[c] + num;
		if (b > 255) {
			b = 255;
		}
		int nm = num / 2;
		g = g - nm; // убавляем зелень
		if (g < 0) {
			r = r + g;
		}
		r = r - nm; // убавляем красноту
		if (r < 0) {
			g = g + r;
		}
		if (r < 0) {
			r = 0;
		}
		if (g < 0) {
			g = 0;
		}
		red[c] = r;
		green[c] = g;
		blue[c] = b;
	}

	/** бот краснеет на num */
	void goRed(int num)
	{
		final int c = cur;
		int r = red[c] + num;
		int g = green[c];
		int b = blue[c];
		if (r > 255) {
			r = 255;
		}
		int nm = num / 2;
		g = g - nm; // убавляем зелень
		if (g < 0) {
			b = b + g;
		}
		b = b - nm; // убавляем синеву
		if (b < 0) {
			g = g + b;
		}
		if (b < 0) {
			b = 0;
		}
		if (g < 0) {
			g = 0;
		}
		red[c] = r;
		green[c] = g;
		blue[c] = b;
	}
}
