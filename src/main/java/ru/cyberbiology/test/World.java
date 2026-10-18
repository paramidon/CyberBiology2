package ru.cyberbiology.test;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

import ru.cyberbiology.test.prototype.IWindow;
import ru.cyberbiology.test.prototype.IWorld;
import ru.cyberbiology.test.prototype.record.IRecordManager;
import ru.cyberbiology.test.record.v0.PlaybackManager;
import ru.cyberbiology.test.record.v0.RecordManager;
import ru.cyberbiology.test.record.v0.SnapshotReader;
import ru.cyberbiology.test.util.ProjectProperties;

/**
 * Мир: матрица ботов и долгоживущий поток-обработчик.
 *
 * Состояния обработчика: RUNNING (считает поколения) и PAUSED (спит на мониторе),
 * плюс счетчик "сделать N шагов" для пошагового режима на паузе.
 * Поток создается один раз и не пересоздается при снятии с паузы.
 *
 * Менять мир из других потоков (например, из EDT) можно только через {@link #enqueue(Consumer)}:
 * правки выполняются потоком мира между поколениями.
 */
public class World implements IWorld
{
	public IWindow window;

	PlaybackManager playback;
	IRecordManager recorder;

	/** Размер ячейки карты в пикселях: настройка отображения (не правило мира), {@link #MIN_CELL_SIZE}..{@link #MAX_CELL_SIZE} */
	public static final int MIN_CELL_SIZE = 2;
	public static final int MAX_CELL_SIZE = 6;
	public static final int DEFAULT_CELL_SIZE = 3;
	private static volatile int cellSize = DEFAULT_CELL_SIZE;

	/** Размер ячейки в пикселях: рамка 1 px сверху и слева плюс заливка (при 2 px - сплошная заливка без рамки) */
	public static int cellSize()
	{
		return cellSize;
	}
	public static void setCellSize(int size)
	{
		cellSize = Math.max(MIN_CELL_SIZE, Math.min(MAX_CELL_SIZE, size));
	}

	/** Базовая скорость («Стандартная», ×1), поколений в секунду. Остальные скорости - кратные ей. */
	public static final double BASE_GPS = 60;
	/** Не чаще одного кадра за это время (нс), независимо от скорости обсчета. 30 мс, а не 33: при 60 поколениях/с (16,7 мс) кадр выпадает на каждое второе поколение, т.е. ровно 30 кадров/с. */
	static final long FRAME_INTERVAL_NANOS = 30_000_000L;

	public int width;
	public int height;

	/** Клетки мира (T14: плоские массивы вместо матрицы объектов); новый объект при каждой смене размера */
	public Cells cells;
	public int generation;
	public int population;
	public int organic;

	/**
	 * Параметры правил. Читаются ботами в потоке мира; менять только целиком (копией)
	 * через {@link #setParams(WorldParams)} - из UI это {@code enqueue(w -> w.setParams(p))}.
	 */
	WorldParams params = WorldParams.defaults();

	/**
	 * Исправления правил (T7): генные команды 31 и 49, botEat (здоровье и минералы жертвы не уходят ниже нуля,
	 * минералы жертвы вычитаются один раз), goGreen (верхний предел зелени 255).
	 * true - исправленные правила (по умолчанию); false - прежнее поведение, при котором хеш
	 * {@code DeterminismTest} совпадает со значением до T7. Менять до запуска или в потоке мира через {@link #enqueue(Consumer)}.
	 */
	public boolean fixedRules = true;

	/**
	 * Множитель солнца текущего поколения ({@link WorldParams#sunScale(int)}). Считается один раз в начале
	 * поколения и читается ботами (Bot.botEatSun, Bot.isHealthGrow). Сезоны выключены - всегда 1.0.
	 */
	double sunScale = 1.0;

	/** Единственный генератор случайных чисел мира. Используется только потоком мира. */
	private SplittableRandom random;
	private long seed;

	// ===================== состояние обработчика (под защитой lock) =====================
	private final Object lock = new Object();
	private Thread worker;
	private boolean paused = true;
	private boolean terminated;
	/** сколько поколений осталось сделать в пошаговом режиме */
	private int pendingSteps;
	/** запрошена перерисовка */
	private boolean paintRequested;
	/** целевая скорость, поколений в секунду; 0 или бесконечность - без ограничения */
	private double targetGps = Double.POSITIVE_INFINITY;
	/** нужно заново отсчитать t0/n для выдерживания скорости */
	private boolean rebasePacing = true;
	/** время начала отсчета (нс) и число поколений с этого момента */
	private long paceT0;
	private long paceN;

	/** очередь правок мира от других потоков */
	private final ConcurrentLinkedQueue<Edit> edits = new ConcurrentLinkedQueue<>();
	private volatile double actualGps;

	/** правка мира; modifies = false - только чтение, перерисовка не нужна */
	private record Edit(Consumer<World> action, boolean modifies) {}

	protected World(IWindow win)
	{
		window = win;
		population = 0;
		generation = 0;
		organic = 0;
		recorder = new RecordManager(this);
		setSeed(System.currentTimeMillis());
		// мир с окном берет параметры из properties.xml; без окна (тесты, бенчмарк) - умолчания
		ProjectProperties props = win == null ? null : win.getProperties();
		params = WorldParams.load(props);
	}
	public World(IWindow win, int width, int height)
	{
		this(win);
		this.setSize(width, height);
	}
	public World(IWindow win, int width, int height, long seed)
	{
		this(win, width, height);
		setSeed(seed);
	}

	@Override
	public void setSize(int width, int height)
	{
		this.width = width;
		this.height = height;
		this.cells = new Cells(this, width, height);
		// служебное состояние органики относилось к прежней матрице
		decayQueue.clear();
		decayTracking = false;
		holdUsed = false;
	}

	/** Следующий уникальный номер бота ({@link Cells#serial}); не сбрасывается при новом мире */
	private int nextSerial = 1;

	int newSerial()
	{
		return nextSerial++;
	}

	/**
	 * Раскладывает ботов по клеткам (поверх того, что там было) и восстанавливает связи многоклеточных по
	 * координатам. Связь сохраняется, только если оба звена живые и ссылаются друг на друга: при обычной работе
	 * связи всегда взаимные, невзаимные бывают лишь в испорченном файле. Бот с состоянием 0 ({@link Bot#LV_FREE},
	 * «место свободно») оставляет клетку пустой.
	 */
	@Override
	public void setBots(Collection<BotData> bots)
	{
		final Cells s = cells;
		int[] rawPrev = new int[s.size];
		int[] rawNext = new int[s.size];
		Arrays.fill(rawPrev, -1);
		Arrays.fill(rawNext, -1);
		for (BotData b : bots)
		{
			int c = s.index(b.x, b.y);
			if (b.alive == Bot.LV_FREE)
			{
				if (s.alive[c] != 0)
					s.deleteBot(c);
				rawPrev[c] = rawNext[c] = -1;
				continue;
			}
			s.spawn(b.x, b.y);
			s.alive[c] = (byte) b.alive;
			s.health[c] = b.health;
			s.mineral[c] = b.mineral;
			s.red[c] = b.c_red;
			s.green[c] = b.c_green;
			s.blue[c] = b.c_blue;
			s.adr[c] = (byte) b.adr;
			s.direction[c] = (byte) b.direction;
			s.setGenome(c, b.mind);
			rawPrev[c] = b.mprevX > -1 && b.mprevY > -1 ? s.index(b.mprevX, b.mprevY) : -1;
			rawNext[c] = b.mnextX > -1 && b.mnextY > -1 ? s.index(b.mnextX, b.mnextY) : -1;
		}
		for (int c = 0; c < s.size; c++)
		{
			if (s.alive[c] == 0)
				continue;
			s.mprev[c] = -1;
			s.mnext[c] = -1;
			if (s.alive[c] != Bot.LV_ALIVE)
				continue;
			int p = rawPrev[c];
			if (p >= 0 && s.alive[p] == Bot.LV_ALIVE && rawNext[p] == c)
				s.mprev[c] = p;
			int n = rawNext[c];
			if (n >= 0 && s.alive[n] == Bot.LV_ALIVE && rawPrev[n] == c)
				s.mnext[c] = n;
		}
	}

	/**
	 * Задает зерно генератора случайных чисел (генератор пересоздается).
	 * Вызывать до запуска или через {@link #enqueue(Consumer)}.
	 */
	public void setSeed(long seed)
	{
		this.seed = seed;
		this.random = new SplittableRandom(seed);
	}

	public long getSeed()
	{
		return seed;
	}

	/** Текущие параметры правил (не менять поля на месте, см. {@link #setParams(WorldParams)}). */
	public WorldParams getParams()
	{
		return params;
	}

	/**
	 * Подставляет параметры правил (берется проверенная копия). Вызывать до запуска
	 * или в потоке мира через {@link #enqueue(Consumer)}.
	 */
	public void setParams(WorldParams newParams)
	{
		this.params = newParams.copy().clamp();
	}

	@Override
	public SplittableRandom getRandom()
	{
		return random;
	}

	public void paint()
	{
		if (window != null)
			window.paint();
	}
	/** Настройки проекта; {@code null}, если у мира нет окна (тесты, бенчмарк): вызывающий должен это учитывать. */
	@Override
	public ProjectProperties getProperties()
	{
		return window == null ? null : window.getProperties();
	}

	@Override
	public void reportError(String message)
	{
		if (window != null)
			window.showError(message);
		else
			System.err.println(message);
	}

	// ============================== одно поколение ==============================

	/** Обсчитывает одно поколение. Вызывается только потоком мира (или в {@link #runHeadless(int)}). */
	private void doGeneration()
	{
		boolean rec = recorder.isRecording(); // запоминаем флаг
												// "записывать" на
												// полную итерацию кадра
		if (rec)// вызываем обработчика "старт кадра"
			recorder.startFrame();
		final WorldParams p = params;
		sunScale = p.sunScale(generation); // сезоны: один раз за поколение, а не на каждого бота
		syncOrganic(p);
		// порядок обхода по x: на нечетных поколениях справа налево, если включено (по y всегда сверху вниз)
		final boolean reverse = p.scanAlternate && (generation & 1) == 1;
		final int xFirst = reverse ? width - 1 : 0;
		final int xStep = reverse ? -1 : 1;
		// обходим клетки по строкам (T14: массивы читаются подряд)
		final Cells s = cells;
		final byte[] alive = s.alive;
		final int[] lastStep = s.lastStep;
		final int gen = generation;
		final int w = width;
		for (int y = 0; y < height; y++)
		{
			final int row = y * w;
			for (int i = 0, x = xFirst; i < w; i++, x += xStep)
			{
				int c = row + x;
				byte a = alive[c];
				if (a == 0)
					continue;
				if (a == Bot.LV_ORGANIC_HOLD)
				{
					// лежащая органика сама ничего не делает; в запись кадра она попадает как раньше
					if (rec)
						recorder.writeBot(s, c);
					continue;
				}
				// бот, уже сходивший в этом поколении (переместился сюда вниз/вправо), пропускаем
				if (lastStep[c] != gen)
				{
					lastStep[c] = gen;
					int moved = s.step(c, x, y); // выполняем шаг бота
					if (rec)
					{
						// пишем там, где бот стоит теперь: шагнувший вниз/вправо иначе не попадал в кадр совсем
						recorder.writeBot(s, moved);
					}
				}
			}
		}
		if (rec)// вызываем обработчика "конец кадра"
			recorder.stopFrame();
		generation = generation + 1;
	}

	// ============================== органика (T8) ==============================

	/**
	 * Была ли органика переведена в {@link Bot#LV_ORGANIC_HOLD} с последней проверки. Нужно только для того, чтобы
	 * при выключении {@link WorldParams#organicHold} один раз разбудить всю лежащую органику.
	 */
	boolean holdUsed;

	/** Запись очереди исчезновения: бот (по {@link Cells#serial}), поколение появления органики, клетка в тот момент */
	private record Decay(int serial, int since, int cell)
	{
	}

	/** Органика в порядке появления; ведется, только пока включен {@link WorldParams#organicLifetime} */
	private final ArrayDeque<Decay> decayQueue = new ArrayDeque<>();
	private boolean decayTracking;

	/** Будит всю лежащую органику (после загрузки снимка и при выключении {@link WorldParams#organicHold}). */
	public void wakeAllOrganic()
	{
		byte[] alive = cells.alive;
		for (int c = 0; c < alive.length; c++)
			if (alive[c] == Bot.LV_ORGANIC_HOLD)
				alive[c] = Bot.LV_ORGANIC_SINK;
		holdUsed = false;
	}

	/** Бот в клетке c только что стал органикой (смерть, правка): запоминаем поколение и ставим в очередь исчезновения. */
	public void organicBorn(int c)
	{
		cells.organicSince[c] = generation;
		if (decayTracking)
			decayQueue.add(new Decay(cells.serial[c], generation, c));
	}

	/**
	 * Где сейчас органика из очереди: она может только тонуть, не больше чем на клетку за поколение, поэтому
	 * ищем в столбце ниже записанной клетки. -1 - ее уже нет (съели, стерли).
	 */
	private int findDecaying(Decay d)
	{
		final Cells s = cells;
		int maxRows = generation - d.since() + 1;
		for (int c = d.cell(), k = 0; c < s.size && k <= maxRows; c += s.width, k++)
			if (s.serial[c] == d.serial() && s.alive[c] != 0)
				return s.alive[c] <= Bot.LV_ORGANIC_SINK ? c : -1;
		return -1;
	}

	/** Вызывается в начале поколения: приводит служебное состояние органики в соответствие с параметрами и убирает истекшую. */
	private void syncOrganic(WorldParams p)
	{
		if (!p.organicHold && holdUsed)
			wakeAllOrganic();
		int life = p.organicLifetime;
		final Cells s = cells;
		if (life > 0 && !decayTracking)
		{
			// исчезновение включили: органика, появившаяся раньше, отсчитывает срок от этого поколения
			decayTracking = true;
			decayQueue.clear();
			ArrayList<Decay> all = new ArrayList<>();
			for (int c = 0; c < s.size; c++) // по строкам, как обход мира
			{
				byte a = s.alive[c];
				if (a != 0 && a <= Bot.LV_ORGANIC_SINK)
				{
					if (s.organicSince[c] < 0 || s.organicSince[c] > generation)
						s.organicSince[c] = generation;
					all.add(new Decay(s.serial[c], s.organicSince[c], c));
				}
			}
			all.sort(Comparator.comparingInt(Decay::since)); // сортировка устойчивая: порядок обхода сохраняется
			decayQueue.addAll(all);
		} else if (life <= 0 && decayTracking)
		{
			decayTracking = false;
			decayQueue.clear();
		}
		if (decayTracking)
		{
			Decay d;
			while ((d = decayQueue.peek()) != null && generation - d.since() >= life)
			{
				decayQueue.poll();
				// органику могли съесть или стереть, пока она ждала: тогда ее в клетке уже нет
				int c = findDecaying(d);
				if (c >= 0)
					s.deleteBot(c);
			}
		}
	}

	/**
	 * Синхронно обсчитывает n поколений в вызывающем потоке, без отрисовки.
	 * Только для мира без запущенного потока (тесты, бенчмарки).
	 */
	public void runHeadless(int n)
	{
		synchronized (lock)
		{
			if (worker != null)
				throw new IllegalStateException("Поток мира уже запущен");
		}
		applyEdits();
		for (int i = 0; i < n; i++)
			doGeneration();
	}

	// ============================== поток мира ==============================

	/** Выполняет накопленные правки; возвращает true, если мир мог измениться. */
	private boolean applyEdits()
	{
		boolean modified = false;
		Edit edit;
		while ((edit = edits.poll()) != null)
		{
			try
			{
				edit.action().accept(this);
			} catch (RuntimeException e)
			{
				e.printStackTrace(); // ошибка в правке не должна останавливать мир
			}
			modified |= edit.modifies();
		}
		return modified;
	}

	private void runWorker()
	{
		boolean dirty = false; // мир изменился после последней отрисовки
		long lastPaint = System.nanoTime() - FRAME_INTERVAL_NANOS; // время последнего кадра
		long gpsT0 = System.nanoTime();
		int gpsGen0 = generation;
		boolean gpsReset = true;
		while (true)
		{
			boolean runGeneration = false;
			boolean paintNow;
			boolean stepping = false;
			synchronized (lock)
			{
				try
				{
					while (true)
					{
						if (terminated)
							return;
						boolean hasWork = !edits.isEmpty() || paintRequested;
						if (paused)
						{
							if (pendingSteps > 0)
							{
								pendingSteps--;
								runGeneration = true;
								stepping = true;
								break;
							}
							if (hasWork || dirty)
								break;
							// на паузе спим, пока не разбудят
							actualGps = 0;
							gpsReset = true;
							lock.wait();
							continue;
						}
						double gps = targetGps;
						if (!(gps > 0) || Double.isInfinite(gps))
						{ // без ограничения скорости
							rebasePacing = true;
							runGeneration = true;
							break;
						}
						long now = System.nanoTime();
						if (rebasePacing)
						{
							rebasePacing = false;
							paceT0 = now;
							paceN = 0;
						}
						long deadline = paceT0 + (long) (paceN * 1e9 / gps);
						long left = deadline - now;
						if (left < -1_000_000_000L)
						{ // сильно отстали (мир не успевает) - не догоняем рывком, начинаем отсчет заново
							paceT0 = now;
							paceN = 0;
							left = 0;
						}
						if (left <= 0)
						{
							paceN++;
							runGeneration = true;
							break;
						}
						if (hasWork)
							break; // правки выполняем, не дожидаясь следующего поколения
						lock.wait(left / 1_000_000L, (int) (left % 1_000_000L));
					}
				} catch (InterruptedException e)
				{
					terminated = true;
					return;
				}
				paintNow = paintRequested;
				paintRequested = false;
			}

			boolean edited = applyEdits();
			dirty |= edited;
			// пауза, пришедшая вместе с правкой (новый мир, загрузка снимка), не должна пропустить еще одно поколение
			if (edited && runGeneration && !stepping && isPaused())
				runGeneration = false;

			if (runGeneration)
			{
				try
				{
					doGeneration();
				} catch (RuntimeException e)
				{
					e.printStackTrace();
					pause(); // мир в непонятном состоянии - останавливаемся, но поток не теряем
				}
				dirty = true;
				if (!stepping)
				{ // фактическая скорость
					long now = System.nanoTime();
					if (gpsReset)
					{
						gpsReset = false;
						gpsT0 = now;
						gpsGen0 = generation;
					} else if (now - gpsT0 >= 500_000_000L)
					{
						actualGps = (generation - gpsGen0) * 1e9 / (now - gpsT0);
						gpsT0 = now;
						gpsGen0 = generation;
					}
				}
				// отрисовка по времени, а не по числу поколений: на любой скорости ~30 кадров/с
				if (!paintNow && System.nanoTime() - lastPaint >= FRAME_INTERVAL_NANOS)
					paintNow = true;
			} else if (dirty)
			{
				paintNow = true; // на паузе рисуем актуальную картинку
			}
			if (paintNow)
			{
				paint();
				lastPaint = System.nanoTime();
				dirty = false;
			}
		}
	}

	private void ensureWorker()
	{
		synchronized (lock)
		{
			if (worker == null && !terminated)
			{
				worker = new Thread(this::runWorker, "World worker");
				worker.setDaemon(true);
				worker.start();
			}
		}
	}

	// ============================== API управления ==============================

	/** Запускает обсчет (создает поток при первом вызове). */
	public void start()
	{
		resume();
	}

	public void pause()
	{
		synchronized (lock)
		{
			paused = true;
			actualGps = 0;
			pendingSteps = 0;
			lock.notifyAll();
		}
	}

	public void resume()
	{
		ensureWorker();
		synchronized (lock)
		{
			if (paused)
			{
				paused = false;
				rebasePacing = true;
				lock.notifyAll();
			}
		}
	}

	public void togglePause()
	{
		synchronized (lock)
		{
			if (paused)
				resume();
			else
				pause();
		}
	}

	/** Сделать n поколений. Работает только на паузе, на ходу игнорируется. */
	public void step(int n)
	{
		if (n <= 0)
			return;
		ensureWorker();
		synchronized (lock)
		{
			if (paused)
			{
				pendingSteps += n;
				lock.notifyAll();
			}
		}
	}

	/** true, если обсчет на паузе (или еще не запускался). */
	public boolean isPaused()
	{
		synchronized (lock)
		{
			return paused;
		}
	}

	/** Целевая скорость, поколений в секунду; 0 или Double.POSITIVE_INFINITY - без ограничения. */
	public void setTargetGenerationsPerSecond(double gps)
	{
		if (Double.isNaN(gps) || gps < 0)
			throw new IllegalArgumentException("gps = " + gps);
		synchronized (lock)
		{
			targetGps = gps;
			rebasePacing = true;
			lock.notifyAll();
		}
	}

	public double getTargetGenerationsPerSecond()
	{
		synchronized (lock)
		{
			return targetGps;
		}
	}

	/** Фактическая скорость, поколений в секунду (0 на паузе). */
	public double getActualGenerationsPerSecond()
	{
		return actualGps;
	}

	/**
	 * Ставит правку мира в очередь. Поток мира выполнит ее между поколениями,
	 * а на паузе - сразу (поток будет разбужен). После правки мир перерисовывается.
	 * Это единственный безопасный способ менять мир из UI.
	 */
	public void enqueue(Consumer<World> edit)
	{
		submit(new Edit(edit, true));
	}

	/**
	 * Как {@link #enqueue(Consumer)}, но для операций, которые только читают мир
	 * (снимок, сбор данных для подсказки): перерисовки не будет.
	 */
	public void enqueueRead(Consumer<World> reader)
	{
		submit(new Edit(reader, false));
	}

	private void submit(Edit edit)
	{
		ensureWorker();
		edits.add(edit);
		synchronized (lock)
		{
			lock.notifyAll();
		}
	}

	/** Попросить поток мира перерисовать мир (например, после смены отрисовщика). */
	public void requestPaint()
	{
		ensureWorker();
		synchronized (lock)
		{
			paintRequested = true;
			lock.notifyAll();
		}
	}

	/** Завершает поток мира насовсем. */
	public void shutdown()
	{
		synchronized (lock)
		{
			terminated = true;
			lock.notifyAll();
		}
	}

	// ============================================================================

	public void generateAdam()
	{
		// бот номер 1 - это уже реальный бот
		Cells s = cells;
		int c = s.spawn(width / 2, height / 2); // координаты бота; в многоклеточные цепочки не входит
		s.adr[c] = 0;
		s.health[c] = 990; // энергия
		s.mineral[c] = 0; // минералы
		s.alive[c] = Bot.LV_ALIVE; // отмечаем, что бот живой
		s.red[c] = 170; // задаем цвет бота
		s.blue[c] = 170;
		s.green[c] = 170;
		s.direction[c] = 5; // направление
		Arrays.fill(s.mind, c * Bot.MIND_SIZE, (c + 1) * Bot.MIND_SIZE, (byte) 25); // геном - фотосинтез
		return;
	}
	/**
	 * Начинает новый мир: заданный размер, зерно, один Адам, счетчики с нуля.
	 * Вызывать в потоке мира: {@code world.enqueue(w -> w.resetWorld(...))}.
	 */
	public void resetWorld(int width, int height, long seed)
	{
		setSize(width, height);
		clearCounters();
		setSeed(seed);
		generateAdam();
	}

	/**
	 * Заменяет содержимое мира снимком: размер мира становится размером снимка, связи
	 * многоклеточных восстанавливаются, поколение начинается с 0. Зерно задается явно, потому что
	 * состояние генератора в снимок не входит. Вызывать в потоке мира.
	 */
	public void applySnapshot(SnapshotReader.Snapshot snapshot, long seed)
	{
		setSize(snapshot.width(), snapshot.height());
		clearCounters();
		setSeed(seed);
		setBots(snapshot.bots());
		wakeAllOrganic(); // в снимке лежащая органика могла быть записана как LV_ORGANIC_HOLD
	}

	/**
	 * Читает файл снимка и загружает его в мир (см. {@link #applySnapshot}).
	 * Файл читается целиком до изменения мира: при ошибке мир остается прежним.
	 */
	public void loadSnapshot(File file, long seed) throws IOException
	{
		applySnapshot(SnapshotReader.readSnapshot(file), seed);
	}

	private void clearCounters()
	{
		generation = 0;
		population = 0;
		organic = 0;
	}

	public boolean isRecording()
	{
		return this.recorder.isRecording();
	}

	public void startRecording()
	{
		this.recorder.startRecording();
	}

	public boolean stopRecording()
	{
		return this.recorder.stopRecording();
	}

	/** Ждет, пока запись допишется на диск. */
	public boolean awaitRecordingSaved(long timeoutMillis)
	{
		return this.recorder.awaitSaved(timeoutMillis);
	}

	/**
	 * Ставит в клетку нового бота с умолчаниями прежнего {@code new Bot(world)} (живой, энергия 5, направление 2,
	 * геном из нулей) и возвращает ссылку на него; см. {@link Cells#spawn}. Вызывать в потоке мира.
	 */
	public Bot newBot(int x, int y)
	{
		return new Bot(this, cells.spawn(x, y));
	}

	/** Все боты мира (живые и органика) по строкам: сверху вниз, слева направо. Вызывать в потоке мира. */
	public List<Bot> bots()
	{
		List<Bot> list = new ArrayList<>();
		for (int c = 0; c < cells.size; c++)
			if (cells.alive[c] != 0)
				list.add(new Bot(this, c));
		return list;
	}

	/** Бот (фасад) в клетке или {@code null}, если клетка пуста. Вызывать в потоке мира. */
	public Bot getBot(int botX, int botY)
	{
		int c = cells.index(botX, botY);
		return cells.alive[c] == 0 ? null : new Bot(this, c);
	}

	@Override
	public int getWidth()
	{
		return width;
	}

	@Override
	public int getHeight()
	{
		return height;
	}

	public boolean haveRecord()
	{
		return this.recorder.haveRecord();
	}

	/** Сохраняет снимок мира. Вызывать в потоке мира: {@code world.enqueueRead(World::makeSnapShot)}. */
	public void makeSnapShot()
	{
		this.recorder.makeSnapShot();
	}
	@Override
	public Cells getCells()
	{
		return cells;
	}
	public void openFile(File file)
	{
		closePlayback();
		playback = new PlaybackManager(this, file);
	}
	/** Останавливает проигрывание записи, если оно идет. */
	public void closePlayback()
	{
		if (playback != null)
		{
			playback.stop();
			playback = null;
		}
	}
}
