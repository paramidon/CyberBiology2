package ru.cyberbiology.test;


import ru.cyberbiology.test.gene.GeneAttack;
import ru.cyberbiology.test.gene.GeneCareAbsolutelyDirection;
import ru.cyberbiology.test.gene.GeneCareRelativeDirection;
import ru.cyberbiology.test.gene.GeneChangeDirectionAbsolutely;
import ru.cyberbiology.test.gene.GeneChangeDirectionRelative;
import ru.cyberbiology.test.gene.GeneEatAbsoluteDirection;
import ru.cyberbiology.test.gene.GeneEatRelativeDirection;
import ru.cyberbiology.test.gene.GeneFlattenedHorizontally;
import ru.cyberbiology.test.gene.GeneFullAroud;
import ru.cyberbiology.test.gene.GeneGiveAbsolutelyDirection;
import ru.cyberbiology.test.gene.GeneGiveRelativeDirection;
import ru.cyberbiology.test.gene.GeneIsHealthGrow;
import ru.cyberbiology.test.gene.GeneIsMineralGrow;
import ru.cyberbiology.test.gene.GeneIsMultiCell;
import ru.cyberbiology.test.gene.GeneLookAbsoluteDirection;
import ru.cyberbiology.test.gene.GeneLookRelativeDirection;
import ru.cyberbiology.test.gene.GeneMineralToEnergy;
import ru.cyberbiology.test.gene.GeneMutate;
import ru.cyberbiology.test.gene.GeneMyHealth;
import ru.cyberbiology.test.gene.GeneMyLevel;
import ru.cyberbiology.test.gene.GeneMyMineral;
import ru.cyberbiology.test.gene.GenePhotosynthesis;
import ru.cyberbiology.test.gene.GeneStepInAbsolutelyDirection;
import ru.cyberbiology.test.gene.GeneStepInRelativeDirection;
import ru.cyberbiology.test.gene.GeneСreateBot;
import ru.cyberbiology.test.gene.GeneСreateCell;
import ru.cyberbiology.test.prototype.IBot;
import ru.cyberbiology.test.prototype.IWorld;
import ru.cyberbiology.test.prototype.gene.IBotGeneController;

/**
 * Бот - легкая ссылка на бота в мире (T14). Сами данные лежат в плоских массивах {@link Cells}; ссылка помнит
 * мир, уникальный номер бота ({@link Cells#serial}) и клетку, где видела его последний раз. Если бот сместился,
 * ссылка находит его по номеру (сначала в соседних клетках, потом во всем мире); если исчез (съеден, стерт,
 * исчезла органика, новый мир) - {@link #exists()} возвращает false, а чтение полей бросает
 * {@link IllegalStateException}.
 *
 * Нужна интерфейсу (инспектор, редактор генома, подсказки), тестам и классам gene/* ({@link IBot}: их
 * {@code onGene} - эталон для {@code BotDispatchTest}). В горячем пути мира не используется.
 * Вызывать только в потоке мира (или в мире без запущенного потока).
 *
 * Здесь же константы состояний и таблицы обработчиков команд генома (подписи команд).
 */
public final class Bot implements IBot
{
    /** Команды генома по прежним правилам (World.fixedRules = false): команды 31 и 49 не назначены. */
    static final IBotGeneController[] geneControllerOld = new IBotGeneController[64];
    /** Команды генома с исправлениями T7 (World.fixedRules = true, по умолчанию): плюс 31 и 49. */
    static final IBotGeneController[] geneController = new IBotGeneController[64];
    static
    {
	    geneControllerOld[23]	= new GeneChangeDirectionRelative(); //23 сменить направление относительно
	    geneControllerOld[24]	= new GeneChangeDirectionAbsolutely(); //24 сменить направление абсолютно
	    geneControllerOld[25]	= new GenePhotosynthesis();//25 фотосинтез
	    geneControllerOld[26]	= new GeneStepInRelativeDirection();//26 шаг   в относительном направлении
	    geneControllerOld[27]	= new GeneStepInAbsolutelyDirection();//27 шаг   в абсолютном направлении
	    geneControllerOld[28]	= new GeneEatRelativeDirection();//28 шаг  съесть в относительном направлении
	    geneControllerOld[29]	= new GeneEatAbsoluteDirection();//29 шаг  съесть в абсолютном направлении
	    geneControllerOld[30]	= new GeneLookRelativeDirection();//30 шаг  посмотреть в относительном направлении
	    
	    geneControllerOld[32]	= new GeneCareRelativeDirection();//32 шаг делится   в относительном напралении
	    geneControllerOld[42]	= geneControllerOld[32];
	    
	    geneControllerOld[33]	= new GeneCareAbsolutelyDirection();//33 шаг делится   в абсолютном напралении
	    geneControllerOld[50]	= geneControllerOld[33];
	    
	    geneControllerOld[34]	= new GeneGiveRelativeDirection();//34 шаг отдать   в относительном напралении
	    geneControllerOld[51]	= geneControllerOld[34];
	    
	    geneControllerOld[35]	= new GeneGiveAbsolutelyDirection();//35 шаг отдать   в абсолютном напралении
	    geneControllerOld[52]	= geneControllerOld[35];
	    
	    geneControllerOld[36]	= new GeneFlattenedHorizontally();//36 выравнится по горизонтали
	    geneControllerOld[37]	= new GeneMyLevel();//37 высота бота
	    geneControllerOld[38]	= new GeneMyHealth();//38 здоровье бота
	    geneControllerOld[39]	= new GeneMyMineral();//39 минералы бота
	    geneControllerOld[40]	= new GeneСreateCell();//40 создать клетку многоклеточного
	    geneControllerOld[41]	= new GeneСreateBot();//40 создать клетку одноклеточного
	    //42 занято
	    geneControllerOld[43]	= new GeneFullAroud();//43  окружен ли бот
	    geneControllerOld[44]	= new GeneIsHealthGrow();//44  окружен ли бот
	    geneControllerOld[45]	= new GeneIsMineralGrow();//45  прибавляются ли минералы
	    geneControllerOld[46]	= new GeneIsMultiCell();//46  многоклеточный
	    geneControllerOld[47]	= new GeneMineralToEnergy();//47  преобразовать минералы в энерию
	    geneControllerOld[48]	= new GeneMutate();//48  мутировать
	    
	    
    }
    
    static
    {
        // исправления T7: команды, которые были написаны, но не назначены (см. World.fixedRules)
        System.arraycopy(geneControllerOld, 0, geneController, 0, geneController.length);
        geneController[31] = new GeneLookAbsoluteDirection(); //31 посмотреть в абсолютном направлении
        geneController[49] = new GeneAttack(); //49 генная атака
    }


    public static final int MIND_SIZE = 64; //Объем генома

    //===================          BOT.LIVING                 ======================
    /**
     * место свободно, здесь может быть размещен новый бот (в {@link Cells#alive} - пустая клетка)
     */
    public static final int LV_FREE = 0;
    /**
     * бот погиб и представляет из себя органику в подвешенном состоянии
     */
    public static final int LV_ORGANIC_HOLD = 1;
    /**
     * ораника начинает тонуть, пока не встретит препятствие, после чего остается в подвешенном состоянии(LV_ORGANIC_HOLD)
     */
    public static final int LV_ORGANIC_SINK = 2;
    /**
     * живой бот
     */
    public static final int LV_ALIVE = 3;

	/** Обработчик команды (для инспектора и редактора генома); {@code null} - команды нет, это безусловный переход */
	public static IBotGeneController getGeneController(int command)
	{
		return command >= 0 && command < geneController.length ? geneController[command] : null;
	}

	// ============================== ссылка ==============================

	private final World world;
	private final int serial;
	/** клетка, где бота видели последний раз */
	private int hint;

	/** Ссылка на бота, который сейчас стоит в клетке c (клетка не должна быть пустой) */
	Bot(World world, int c)
	{
		this.world = world;
		this.serial = world.cells.serial[c];
		this.hint = c;
	}

	/** Клетка, где бот сейчас, или -1, если его в мире больше нет */
	public int cell()
	{
		Cells s = world.cells;
		int c = hint;
		if (c < s.size && s.alive[c] != 0 && s.serial[c] == serial)
			return c;
		// сместился: сначала соседние клетки (бот ходит не дальше чем на клетку за поколение), потом весь мир
		if (c < s.size)
		{
			int x0 = s.xOf(c);
			int y0 = s.yOf(c);
			for (int dy = -1; dy <= 1; dy++)
			{
				int y = y0 + dy;
				if (y < 0 || y >= s.height)
					continue;
				for (int dx = -1; dx <= 1; dx++)
				{
					int x = Math.floorMod(x0 + dx, s.width);
					int n = s.index(x, y);
					if (s.alive[n] != 0 && s.serial[n] == serial)
						return hint = n;
				}
			}
		}
		for (int n = 0; n < s.size; n++)
			if (s.alive[n] != 0 && s.serial[n] == serial)
				return hint = n;
		return -1;
	}

	/** Бот еще в мире (жив или органика) */
	public boolean exists()
	{
		return cell() >= 0;
	}

	/** Бот в мире и жив */
	public boolean isAlive()
	{
		int c = cell();
		return c >= 0 && world.cells.alive[c] == LV_ALIVE;
	}

	private int c()
	{
		int c = cell();
		if (c < 0)
			throw new IllegalStateException("Бота #" + serial + " больше нет в мире");
		return c;
	}

	/** Клетки мира с текущим ботом = этот бот (для вызова правил) */
	private Cells at()
	{
		int c = c();
		Cells s = world.cells;
		s.select(c);
		return s;
	}

	/** После действия бот мог сместиться: запоминаем новую клетку */
	private <T> T after(Cells s, T result)
	{
		hint = s.cur;
		return result;
	}

	@Override
	public boolean equals(Object o)
	{
		return o instanceof Bot b && b.world == world && b.serial == serial;
	}

	@Override
	public int hashCode()
	{
		return serial;
	}

	@Override
	public String toString()
	{
		int c = cell();
		return c < 0 ? "Bot#" + serial + "(нет в мире)" : "Bot#" + serial + "(" + getX() + ", " + getY() + ")";
	}

	// ============================== поля ==============================

	public int getSerial() { return serial; }
	public int getX() { return world.cells.xOf(c()); }
	@Override
	public int getY() { return world.cells.yOf(c()); }
	@Override
	public int getHealth() { return world.cells.health[c()]; }
	@Override
	public int getMineral() { return world.cells.mineral[c()]; }
	public int getAlive() { return world.cells.alive[c()]; }
	public int getAdr() { return world.cells.adr[c()]; }
	@Override
	public int getDirection() { return world.cells.direction[c()]; }
	public int getRed() { return world.cells.red[c()]; }
	public int getGreen() { return world.cells.green[c()]; }
	public int getBlue() { return world.cells.blue[c()]; }
	public int getLastStepGeneration() { return world.cells.lastStep[c()]; }
	public int getOrganicSince() { return world.cells.organicSince[c()]; }
	/** Копия генома */
	public byte[] getMind() { return world.cells.genome(c()); }
	public int getGene(int i) { return world.cells.mind[c() * MIND_SIZE + i]; }
	/** Предыдущее звено многоклеточного или {@code null} */
	public Bot getPrev()
	{
		int p = world.cells.mprev[c()];
		return p < 0 ? null : new Bot(world, p);
	}
	/** Следующее звено многоклеточного или {@code null} */
	public Bot getNext()
	{
		int n = world.cells.mnext[c()];
		return n < 0 ? null : new Bot(world, n);
	}

	public void setHealth(int v) { world.cells.health[c()] = v; }
	public void setMineral(int v) { world.cells.mineral[c()] = v; }
	/** Состояние 1..3 ({@link #LV_ORGANIC_HOLD}, {@link #LV_ORGANIC_SINK}, {@link #LV_ALIVE}); 0 - убрать бота нельзя, см. {@link #delete()} */
	public void setAlive(int v)
	{
		if (v < LV_ORGANIC_HOLD || v > LV_ALIVE)
			throw new IllegalArgumentException("alive = " + v);
		world.cells.alive[c()] = (byte) v;
	}
	public void setAdr(int v) { world.cells.adr[c()] = (byte) v; }
	public void setColor(int r, int g, int b)
	{
		int c = c();
		world.cells.red[c] = r;
		world.cells.green[c] = g;
		world.cells.blue[c] = b;
	}
	public void setGene(int i, int v) { world.cells.mind[c() * MIND_SIZE + i] = (byte) v; }
	/** Заменяет геном (64 байта, без проверки значений) */
	public void setMind(byte[] genome) { world.cells.setGenome(c(), genome); }
	public void setLastStepGeneration(int v) { world.cells.lastStep[c()] = v; }
	public void setOrganicSince(int v) { world.cells.organicSince[c()] = v; }
	/** Связывает в цепочку: {@code next} идет следом за этим ботом */
	public void linkNext(Bot next) { world.cells.link(c(), next.c()); }

	/** Убирает бота из мира (связи с соседями по цепочке снимаются) */
	public void delete() { world.cells.deleteBot(c()); }

	/** Превращает бота в органику (как смерть от голода) */
	public void toOrganic() { world.cells.bot2Organic(c()); }

	// ============================== действия ==============================

	/** Ход бота (как в поколении, но без отметки lastStep) */
	public void step()
	{
		int c = c();
		Cells s = world.cells;
		hint = s.step(c, s.xOf(c), s.yOf(c));
	}

	/** Одна команда генома через switch (см. {@link Cells#runCommand}) */
	boolean runCommand(int command, boolean fixed)
	{
		Cells s = at();
		return after(s, s.runCommand(command, fixed));
	}

	/** Органика тонет на клетку вниз (см. {@link Cells#sink}) */
	boolean sink()
	{
		Cells s = at();
		return after(s, s.sink());
	}

	/** Родня ли бот other этому боту: 0 - нет, 1 - да */
	int isRelative(Bot other)
	{
		return world.cells.isRelative(c(), other.c());
	}

	/** Бот зеленеет (для тестов цвета) */
	void goGreen(int num)
	{
		at().goGreen(num);
	}

	// ============================== IBot (для классов gene/*) ==============================

	@Override
	public IWorld getWorld()
	{
		return world;
	}
	@Override
	public int getParam()
	{
		return at().botGetParam();
	}
	@Override
	public void setDirection(int newdrct)
	{
        if (newdrct >= 8)
            newdrct = newdrct - 8; // результат должен быть в пределах от 0 до 8
		world.cells.direction[c()] = (byte) newdrct;
	}
	@Override
	public void incCommandAddress(int i)
	{
		at().botIncCommandAddress(i);
	}
	@Override
	public void eatSun()
	{
		at().botEatSun();
	}
	@Override
	public void indirectIncCmdAddress(int a)
	{
		at().botIndirectIncCmdAddress(a);
	}
	@Override
	public int isMulti()
	{
		return world.cells.isMulti(c());
	}
	@Override
	public int move(int drct, int i)
	{
		Cells s = at();
		return after(s, s.botMove(drct, i));
	}
	@Override
	public int eat(int drct, int i)
	{
		return at().botEat(drct, i);
	}
	@Override
	public int seeBots(int drct, int i)
	{
		return at().botSeeBots(drct, i);
	}
	@Override
	public int care(int drct, int i)
	{
		return at().botCare(drct, i);
	}
	@Override
	public int give(int drct, int i)
	{
		return at().botGive(drct, i);
	}
	@Override
	public void Double()
	{
		at().botDouble();
	}
	@Override
	public void multi()
	{
		at().botMulti();
	}
	@Override
	public int fullAroud()
	{
		return at().fullAroud();
	}
	@Override
	public int isHealthGrow()
	{
		return at().isHealthGrow();
	}
	@Override
	public void mineral2Energy()
	{
		at().botMineral2Energy();
	}
	@Override
	public void setMind(byte ma, byte mc)
	{
		world.cells.mind[c() * MIND_SIZE + ma] = mc;
	}
	@Override
	public void genAttack()
	{
		at().botGenAttack();
	}
}
