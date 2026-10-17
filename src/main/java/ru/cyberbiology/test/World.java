package ru.cyberbiology.test;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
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

	public static final int BOTW = 4;
	public static final int BOTH = 4;

	/** Базовая скорость («Стандартная», ×1), поколений в секунду. Остальные скорости - кратные ей. */
	public static final double BASE_GPS = 60;
	/** Не чаще одного кадра за это время (нс), независимо от скорости обсчета. 30 мс, а не 33: при 60 поколениях/с (16,7 мс) кадр выпадает на каждое второе поколение, т.е. ровно 30 кадров/с. */
	static final long FRAME_INTERVAL_NANOS = 30_000_000L;

	public int width;
	public int height;

	public Bot[][] matrix; // Матрица мира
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
		this.matrix = new Bot[width][height];
		// служебное состояние органики относилось к прежней матрице
		decayQueue.clear();
		decayTracking = false;
		holdUsed = false;
	}

	@Override
	public void setBot(Bot bot)
	{
		this.matrix[bot.x][bot.y] = bot;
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
		// обновляем матрицу
		for (int y = 0; y < height; y++)
		{
			for (int i = 0, x = xFirst; i < width; i++, x += xStep)
			{
				Bot bot = matrix[x][y];
				if (bot == null)
					continue;
				if (bot.alive == Bot.LV_ORGANIC_HOLD)
				{
					// лежащая органика сама ничего не делает; в запись кадра она попадает как раньше
					if (rec)
						recorder.writeBot(bot, x, y);
					continue;
				}
				// бот, уже сходивший в этом поколении (переместился сюда вниз/вправо), пропускаем
				if (bot.lastStepGeneration != generation)
				{
					bot.lastStepGeneration = generation;
					bot.step(); // выполняем шаг бота
					if (rec && matrix[bot.x][bot.y] == bot)
					{
						// вызываем обработчика записи бота; пишем там, где бот стоит теперь:
						// шагнувший вниз/вправо иначе не попадал в кадр совсем (в старой клетке пусто, а в новой его пропускает обход)
						recorder.writeBot(bot, bot.x, bot.y);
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
	/** Органика в порядке появления (по {@link Bot#organicSince}); ведется, только пока включен {@link WorldParams#organicLifetime} */
	private final ArrayDeque<Bot> decayQueue = new ArrayDeque<>();
	private boolean decayTracking;

	/**
	 * Клетка (x, y) освободилась: если над ней лежит органика, она снова начинает тонуть.
	 * Вызывать из каждого места, которое делает {@code matrix[x][y] = null} (Bot.moveBot, Bot.deleteBot).
	 */
	public void cellEmptied(int x, int y)
	{
		if (y > 0)
		{
			Bot above = matrix[x][y - 1];
			if (above != null && above.alive == Bot.LV_ORGANIC_HOLD)
				above.alive = Bot.LV_ORGANIC_SINK;
		}
	}

	/** Будит всю лежащую органику (после загрузки снимка и при выключении {@link WorldParams#organicHold}). */
	public void wakeAllOrganic()
	{
		for (Bot[] column : matrix)
			for (Bot b : column)
				if (b != null && b.alive == Bot.LV_ORGANIC_HOLD)
					b.alive = Bot.LV_ORGANIC_SINK;
		holdUsed = false;
	}

	/** Бот только что стал органикой (смерть, правка): запоминаем поколение и ставим в очередь исчезновения. */
	public void organicBorn(Bot bot)
	{
		bot.organicSince = generation;
		if (decayTracking)
			decayQueue.add(bot);
	}

	/** Вызывается в начале поколения: приводит служебное состояние органики в соответствие с параметрами и убирает истекшую. */
	private void syncOrganic(WorldParams p)
	{
		if (!p.organicHold && holdUsed)
			wakeAllOrganic();
		int life = p.organicLifetime;
		if (life > 0 && !decayTracking)
		{
			// исчезновение включили: органика, появившаяся раньше, отсчитывает срок от этого поколения
			decayTracking = true;
			decayQueue.clear();
			ArrayList<Bot> all = new ArrayList<>();
			for (int y = 0; y < height; y++)
				for (int x = 0; x < width; x++)
				{
					Bot b = matrix[x][y];
					if (b != null && b.alive <= Bot.LV_ORGANIC_SINK)
					{
						if (b.organicSince < 0 || b.organicSince > generation)
							b.organicSince = generation;
						all.add(b);
					}
				}
			all.sort(Comparator.comparingInt(b -> b.organicSince)); // сортировка устойчивая: порядок обхода сохраняется
			decayQueue.addAll(all);
		} else if (life <= 0 && decayTracking)
		{
			decayTracking = false;
			decayQueue.clear();
		}
		if (decayTracking)
		{
			Bot b;
			while ((b = decayQueue.peek()) != null && generation - b.organicSince >= life)
			{
				decayQueue.poll();
				// органику могли съесть или стереть, пока она ждала: тогда ее в клетке уже нет
				if (b.alive <= Bot.LV_ORGANIC_SINK && matrix[b.x][b.y] == b)
					b.deleteBot(b);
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
		// ========== 1 ==============
		// бот номер 1 - это уже реальный бот
		Bot bot = new Bot(this);

		bot.adr = 0;
		bot.x = width / 2; // координаты бота
		bot.y = height / 2;
		bot.health = 990; // энергия
		bot.mineral = 0; // минералы
		bot.alive = 3; // отмечаем, что бот живой
		bot.c_red = 170; // задаем цвет бота
		bot.c_blue = 170;
		bot.c_green = 170;
		bot.direction = 5; // направление
		bot.mprev = null; // бот не входит в многоклеточные цепочки, поэтому
							// ссылки
		bot.mnext = null; // на предыдущего, следующего в многоклеточной цепочке
							// пусты
		for (int i = 0; i < 64; i++)
		{ // заполняем геном командой 25 - фотосинтез
			bot.mind[i] = 25;
		}

		matrix[bot.x][bot.y] = bot; // даём ссылку на бота в массиве world[]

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
		for (Bot bot : snapshot.bots())
			setBot(bot);
		restoreLinks();
		wakeAllOrganic(); // в снимке лежащая органика могла быть записана как LV_ORGANIC_HOLD
	}

	/**
	 * Читает файл снимка и загружает его в мир (см. {@link #applySnapshot}).
	 * Файл читается целиком до изменения мира: при ошибке мир остается прежним.
	 */
	public void loadSnapshot(File file, long seed) throws IOException
	{
		applySnapshot(SnapshotReader.readSnapshot(file, this), seed);
	}

	private void clearCounters()
	{
		generation = 0;
		population = 0;
		organic = 0;
	}

	public void restoreLinks()
	{
		for (int y = 0; y < height; y++)
		{
			for (int x = 0; x < width; x++)
			{
				if (matrix[x][y] != null)
				{
					if (matrix[x][y].alive == 3)
					{
						Bot bot = matrix[x][y];
						if(bot.mprevX>-1 && bot.mprevY>-1)
						{
							bot.mprev	= matrix[bot.mprevX][bot.mprevY];
						}
						if(bot.mnextX>-1 && bot.mnextY>-1)
						{
							bot.mnext	= matrix[bot.mnextX][bot.mnextY];
						}
					}
				}
			}
		}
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

	public Bot getBot(int botX, int botY)
	{
		return this.matrix[botX][botY];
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
	public Bot[][] getWorldArray()
	{
		return  this.matrix;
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
