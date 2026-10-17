package ru.cyberbiology.test;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.SplittableRandom;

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


public class Bot implements IBot
{

    public int adr;
    public int x;
    public int y;
    public int health;
    public int mineral;
    public int alive;
    public int c_red;
    public int c_green;
    public int c_blue;
    public int direction;
    public Bot mprev;
    public Bot mnext;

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
    public byte[] mind = new byte[MIND_SIZE];                // геном бота содержит 64 команды
    /** чтение генома блоками по 8 байт (для быстрого сравнения геномов) */
    private static final VarHandle MIND_LONG = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.nativeOrder());
    
    //===================          BOT.LIVING                 ======================
    //======= состяние бота, которое отмеченно для каждого бота в массиве bots[] ====================
    /**
     * место свободно, здесь может быть размещен новый бот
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
    public static final int LV_ALIVE = 3;  //
    
    /**
     * Поля нужны для сериализации ботов
     * координаты соседних клеток многоклеточного
     */
	public int mprevX;
	public int mprevY;
	public int mnextX;
	public int mnextY;

	/**
	 * Номер поколения, в котором бот последний раз делал ход.
	 * Нужен, чтобы бот, переместившийся вниз/вправо по ходу обхода матрицы,
	 * не ходил повторно в том же поколении (органика иначе проваливается на дно за один ход).
	 */
	public int lastStepGeneration = -1;

	/** Номер поколения, в котором бот стал органикой (T8, исчезновение органики); -1 - не известно или не органика. */
	public int organicSince = -1;

	World world;
    public Bot(World world) {
    	this.world	= world;
        direction = 2;
        health = 5;
        alive = LV_ALIVE;
        //Class[] parameterTypes = new Class[] { Bot.class}; 
        //BotCommandController.class.getMethod(name, parameterTypes);
    }



    // ====================================================================
    // =========== главная функция жизнедеятельности бота  ================
    // =========== в ней выполняется код его мозга-генома  ================
    // ====================================================================
    public void step()
    {
    	/*
    	if(alive == LV_ORGANIC_SINK || alive == LV_ORGANIC_HOLD)
    	{
    		botMove(this, 5, 1);
    	}*/
    	if (alive == LV_FREE || alive == LV_ORGANIC_HOLD || alive == LV_ORGANIC_SINK)
		  {
			// T8: органика, которая во что-то упёрлась (дно, органика, бот), засыпает (LV_ORGANIC_HOLD):
			// мир такую больше не обходит, пока клетка под ней не освободится (World.cellEmptied)
			if (!sink() && alive == LV_ORGANIC_SINK && world.params.organicHold)
			{
				alive = LV_ORGANIC_HOLD;
				world.holdUsed = true;
			}
		    	return;   //Это труп - выходим!
		  }

        final WorldParams p = world.params; // параметры мира: читаем один раз за ход
        // набор команд зависит от флага исправлений: его тоже читаем один раз за ход
        final boolean fixed = world.fixedRules;

        for (int cyc = 0; cyc < MIND_SIZE/4; cyc++)
        {//15
            if (runCommand(mind[adr], fixed)) // выполняем текущую команду
                break; // команда завершающая - ход окончен
        }



//###########################################################################
//.......  выход из функции и передача управления следующему боту   ........
//.......  но перед выходом нужно проверить, входит ли бот в        ........
//.......  многоклеточную цепочку и если да, то нужно распределить  ........
//.......  энергию и минералы с соседями                            ........
//.......  также проверить, количество накопленой энергии, возможно ........
//.......  пришло время подохнуть или породить потомка              ........

        if (alive == LV_ALIVE)
        {
            int a = isMulti(this);
            // распределяем энергию  минералы по многоклеточному организму
            // возможны три варианта, бот находится внутри цепочки
            // бот имеет предыдущего бота в цепочке и не имеет следующего
            // бот имеет следующего бота в цепочке и не имеет предыдущего
            if (a == 3) {                 // бот находится внутри цепочки
                Bot pb = mprev; // ссылка на предыдущего бота в цепочке
                Bot nb = mnext; // ссылка на следующего бота в цепочке
                // делим минералы .................................................................
                int m = mineral + nb.mineral + pb.mineral; // общая сумма минералов
                //распределяем минералы между всеми тремя ботами
                m = m / 3;
                mineral = m;
                nb.mineral = m;
                pb.mineral = m;
                    // делим энергию ................................................................
                    // проверим, являются ли следующий и предыдущий боты в цепочке крайними .........
                    // если они не являются крайними, то распределяем энергию поровну       .........
                    // связанно это с тем, что в крайних ботах в цепочке должно быть больше энергии ..
                    // что бы они плодили новых ботов и удлиняли цепочку
                int apb = isMulti(pb);
                int anb = isMulti(nb);
                if ((anb == 3) && (apb == 3)) { // если следующий и предыдущий боты не являются крайними
                                                 // то распределяем энергию поровну
                    int h =  health + nb.health + pb.health;
                    h = h / 3;
                    health = h;
                    nb.health = h;
                    pb.health = h;
                }
            }
            // бот является крайним в цепочке и имеет предыдкщего бота
            if (a == 1) {
                Bot pb = mprev; // ссылка на предыдущего бота
                int apb = isMulti(pb);  // проверим, является ли предыдущий бот крайним в цепочке
                if (apb == 3) {   // если нет, то распределяем энергию в пользу текущего бота
                                   // так как он крайний и ему нужна энергия для роста цепочки
                    int h =  health + pb.health;
                    h = h / 4;
                    health = h * 3;
                    pb.health = h;
                }
            }
            // бот является крайним в цепочке и имеет следующего бота
            if (a == 2) {
                Bot nb = mnext; // ссылка на следующего бота
                int anb = isMulti(nb);   // проверим, является ли следующий бот крайним в цепочке
                if (anb == 3) {      // если нет, то распределяем энергию в пользу текущего бота
                                      // так как он крайний и ему нужна энергия для роста цепочки
                    int h =  health + nb.health;
                    h = h / 4;
                    health = h * 3;
                    nb.health = h;
                }
            }
            //******************************************************************************
            //??????????????????????????????????????????????
            //... проверим уровень энергии у бота, возможно пришла пора помереть или родить
            // Вопрос стоит ли так делать, родждение прописано в генных командах
            if (health > p.divisionThreshold) {    // если энергии больше порога (999), то плодим нового бота
                if ((a == 1) || (a == 2)) {
                    botMulti(this); // если бот был крайним в цепочке, то его потомок входит в состав цепочки
                } else {
                    botDouble(this); // если бот был свободным или находился внутри цепочки
                    				// то его потомок рождается свободным
                }
            }
            health =  health - p.stepCost;   // каждый ход отнимает 3 единички здоровья(энегрии)
            if (health < 1) {       // если энергии стало меньше 1
                bot2Organic(this);  // то время умирать, превращаясь в огранику
                return;            // и передаем управление к следующему боту
            }
            // если бот находится на глубине ниже 48 уровня
            // то он автоматом накапливает минералы, но не более 999
            if (y > world.height / p.mineralBand1Den * p.mineralBand1Num) {
                mineral = mineral + p.mineralGain;
                if (y > world.height / p.mineralBand2Den * p.mineralBand2Num) { mineral = mineral + p.mineralGain; }
                if (y > world.height / p.mineralBand3Den * p.mineralBand3Num) { mineral = mineral + p.mineralGain; }
                if (mineral > p.mineralCap) { mineral = p.mineralCap; }
            }
        }
    }
	@Override
	public IWorld getWorld()
	{
		return this.world;
	}

    /**
     * Выполняет одну команду генома (T13: {@code switch} с прямыми вызовами вместо
     * {@code geneController[command].onGene(this)} через интерфейс). Поведение то же, что у классов gene/*
     * (их {@code onGene} остался эталоном, {@code BotDispatchTest} сверяет одно с другим);
     * сами классы нужны для подписей команд (инспектор, редактор генома, подсказки).
     * Число вызовов генератора случайных чисел и их порядок менять нельзя - от них зависит мир.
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
                int newdrct = direction + botGetParam(this) % 8;
                if (newdrct >= 8) {
                    newdrct = newdrct - 8;
                }
                direction = newdrct;
                botIncCommandAddress(this, 2);
                return false;
            }
            case 24: // сменить направление абсолютно
                direction = botGetParam(this) % 8;
                botIncCommandAddress(this, 2);
                return false;
            case 25: // фотосинтез
                botEatSun(this);
                botIncCommandAddress(this, 1);
                return true;
            case 26: // шаг в относительном направлении (перемещаются только одноклеточные)
            case 27: // шаг в абсолютном направлении
                if (isMulti(this) == 0) {
                    // смещение условного перехода 2-пусто  3-стена  4-органика 5-бот 6-родня
                    botIndirectIncCmdAddress(this, botMove(this, botGetParam(this) % 8, command == 26 ? 0 : 1));
                } else {
                    botIncCommandAddress(this, 2);
                }
                return true;
            case 28: // съесть в относительном направлении
                botIndirectIncCmdAddress(this, botEat(this, botGetParam(this) % 8, 0));
                return true;
            case 29: // съесть в абсолютном направлении
                botIndirectIncCmdAddress(this, botEat(this, botGetParam(this) % 8, 1));
                return true;
            case 30: // посмотреть в относительном направлении
                botIndirectIncCmdAddress(this, botSeeBots(this, botGetParam(this) % 8, 0));
                return false;
            case 31: // посмотреть в абсолютном направлении (T7)
                if (!fixed) break; // по старым правилам команды нет: безусловный переход
                botIndirectIncCmdAddress(this, botSeeBots(this, botGetParam(this) % 8, 1));
                return false;
            case 32: case 42: // поделиться в относительном направлении
                botIndirectIncCmdAddress(this, botCare(this, botGetParam(this) % 8, 0));
                return false;
            case 33: case 50: // поделиться в абсолютном направлении
                botIndirectIncCmdAddress(this, botCare(this, botGetParam(this) % 8, 1));
                return false;
            case 34: case 51: // отдать в относительном направлении
                botIndirectIncCmdAddress(this, botGive(this, botGetParam(this) % 8, 0));
                return false;
            case 35: case 52: // отдать в абсолютном направлении
                botIndirectIncCmdAddress(this, botGive(this, botGetParam(this) % 8, 1));
                return false;
            case 36: // выровняться по горизонтали: кидаем монетку
                direction = world.getRandom().nextBoolean() ? 3 : 7;
                botIncCommandAddress(this, 1);
                return false;
            case 37: { // какой мой уровень: параметр 0..63 переводится в 0..высота мира
                int param = botGetParam(this) * world.height / MIND_SIZE;
                botIndirectIncCmdAddress(this, y < param ? 2 : 3);
                return false;
            }
            case 38: { // какое моё здоровье: параметр 0..63 переводится в 0..984
                int param = botGetParam(this) * 1000 / MIND_SIZE;
                botIndirectIncCmdAddress(this, health < param ? 2 : 3);
                return false;
            }
            case 39: { // сколько минералов
                int param = botGetParam(this) * 1000 / MIND_SIZE;
                botIndirectIncCmdAddress(this, mineral < param ? 2 : 3);
                return false;
            }
            case 40: // многоклеточность: внутри цепочки потомок свободный, иначе приклеен к предку
                if (isMulti(this) == 3) {
                    botDouble(this);
                } else {
                    botMulti(this);
                }
                botIncCommandAddress(this, 1);
                return true;
            case 41: { // деление: свободный или внутри цепочки - потомок свободный, крайний - приклеен
                int a = isMulti(this);
                if ((a == 0) || (a == 3)) {
                    botDouble(this);
                } else {
                    botMulti(this);
                }
                botIncCommandAddress(this, 1);
                return true;
            }
            case 43: // окружен ли бот: 1 - окружен, 2 - нет
                botIndirectIncCmdAddress(this, fullAroud(this));
                return false;
            case 44: // приход энергии есть?
                botIndirectIncCmdAddress(this, isHealthGrow(this));
                return false;
            case 45: { // минералы прибавляются? - та же граница, что у накопления минералов в конце хода
                final WorldParams p = world.params;
                botIndirectIncCmdAddress(this, y > world.height / p.mineralBand1Den * p.mineralBand1Num ? 1 : 2);
                return false;
            }
            case 46: { // многоклеточный ли я: 1 - свободный, 2 - с краю цепочки, 3 - внутри
                int mu = isMulti(this);
                botIndirectIncCmdAddress(this, mu == 0 ? 1 : (mu == 3 ? 3 : 2));
                return false;
            }
            case 47: // преобразовать минералы в энергию
                botMineral2Energy(this);
                botIncCommandAddress(this, 1);
                return true;
            case 48: { // мутировать: меняются два случайных байта генома
                SplittableRandom random = world.getRandom();
                byte ma = (byte) random.nextInt(MIND_SIZE);  // 0..63
                byte mc = (byte) random.nextInt(MIND_SIZE);  // 0..63
                mind[ma] = mc;
                ma = (byte) random.nextInt(MIND_SIZE);  // 0..63
                mc = (byte) random.nextInt(MIND_SIZE);  // 0..63
                mind[ma] = mc;
                botIncCommandAddress(this, 1);
                return true;
            }
            case 49: // генная атака (T7)
                if (!fixed) break; // по старым правилам команды нет: безусловный переход
                botGenAttack(this);
                botIncCommandAddress(this, 1);
                return true;
            default:
                break;
        }
        // команды с таким номером нет: безусловный переход, прибавляем к указателю текущей команды значение команды
        botIncCommandAddress(this, command);
        return true;
    }

    /**
     * Органика тонет на одну клетку вниз, если там пусто. То же, что {@code botMove(this, 5, 1) == 2}
     * (абсолютное направление 5 - строго вниз), но без расчета направления и без сравнения геномов
     * с живым ботом снизу: органике важно только, сдвинулась она или нет.
     * @return true - органика сдвинулась
     */
    boolean sink()
    {
        int yt = y + 1;
        if (yt < world.height && world.matrix[x][yt] == null) {
            moveBot(this, x, yt);
            return true;
        }
        return false;
    }



    //жжжжжжжжжжжжжжжжжжжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    // -- получение Х-координаты рядом        ---------
    //  с био по относительному направлению  ----------
    // in - номер бота, направление       --------------
    // out - X -  координата             --------------
    /**
     * получение Х-координаты рядом с био по относительному направлению
     * @param bot
     * @param n направление
     * @return X -  координата 
     */
    int xFromVektorR(Bot bot, int n) {
        int xt = bot.x;
        n = n + bot.direction;
        if (n >= 8) {
            n = n - 8;
        }
        if (n == 0 || n == 6 || n == 7) {
            xt = xt - 1;
            if (xt == -1) {
                xt = world.width - 1;
            }
        } else if (n == 2 || n == 3 || n == 4) {
            xt = xt + 1;
            if (xt == world.width) {
                xt = 0;
            }
        }
        return xt;
    }

    //жжжжжжжжжжжжжжжжжжжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    // -- получение Х-координаты рядом        ---------
    //  с био по абсолютному направлению     ----------
    // in - номер био, направление       --------------
    // out - X -  координата             --------------
    /**
     * получение Х-координаты рядом с био по абсолютному направлению
     * @param bot
     * @param n
     * @return X -  координата
     */
    int xFromVektorA(Bot bot, int n) {
        int xt = bot.x;
        if (n == 0 || n == 6 || n == 7) {
            xt = xt - 1;
            if (xt == -1) {
                xt = world.width - 1;
            }
        } else if (n == 2 || n == 3 || n == 4) {
            xt = xt + 1;
            if (xt == world.width) {
                xt = 0;
            }
        }
        return xt;
    }

    //жжжжжжжжжжжжхжжжжжхжжжжжжхжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    // ------ получение Y-координаты рядом              ---------
    // ---- Y координата по относительному направлению  ----------
    // ---  in - номер бота, направление              ------------
    // ---  out - Y -  координата                    -------------
    /**
     * получение Y-координаты рядом
     * @param bot
     * @param n направление
     * @return Y координата по относительному направлению
     */
    int yFromVektorR(Bot bot, int n) {
        int yt = bot.y;
        n = n + bot.direction;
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

    //жжжжжжжжжжжжхжжжжжхжжжжжжхжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    // ------ получение Y-координаты рядом              ---------
    // ---- Y координата по абсолютному направлению     ----------
    // ---  in - номер бота, направление              ------------
    // ---  out - Y -  координата                    -------------
    /**
     * получение Y-координаты рядом 
     * @param bot
     * @param n направление
     * @return Y координата по абсолютному направлению
     */
    int yFromVektorA(Bot bot, int n) {
        int yt = bot.y;
        if (n == 0 || n == 1 || n == 2) {
            yt = yt - 1;
        } else if (n == 4 || n == 5 || n == 6) {
            yt = yt + 1;
        }
        return yt;
    }

    //жжжжжжжжжжжжжжжжжжжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    //===========   окружен ли бот          ==========
    // ---  in - бот                 ------------
    //===== out  1-окружен  2-нет           ===
    /**
     * окружен ли бот 
     * @param bot
     * @return 1-окружен  2-нет
     */
    int fullAroud(Bot bot) {
        for (int i = 0; i < 8; i++) {
            int xt = xFromVektorR(bot, i);
            int yt = yFromVektorR(bot, i);
            if ((yt >= 0) && (yt < world.height)) {
                if (world.matrix[xt][yt] == null) {
                    return 2;
                }
            }
        }
        return 1;
    }


    //жжжжжжжжжжжжжжжжжжжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    //==== ищет свободные ячейки вокруг бота ============
    //==== начинает спереди и дальше по      ============
    //==== кругу через низ    ( world )      ============
    //==== in  - бот                  ============
    //==== out - номер направление или       ============
    //====  или 8 , если свободных нет       ============
    /**
     * ищет свободные ячейки вокруг бота кругу через низ    ( world )
     * @param bot
     * @return номер направление или 8 , если свободных нет
     */
    int findEmptyDirection(Bot bot) {
        for (int i = 0; i < 8; i++) {
            int xt = xFromVektorR(bot, i);
            int yt = yFromVektorR(bot, i);
            if ((yt >= 0) && (yt < world.height)) {
                if (world.matrix[xt][yt] == null) {
                    return i;
                }
            }
        }
        //........no empty..........
        return 8;
    }

    //жжжжжжжжжжжжжжжжжжжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    // -- получение параметра для команды   --------------
    //  in - bot
    // out - возвращает число из днк, следующее за выполняемой командой
    /**
     * получение параметра для команды
     * 
     * @param bot
     * @return возвращает число из днк, следующее за выполняемой командой
     */
    int botGetParam(Bot bot) {
        int paramadr = bot.adr + 1;
        if (paramadr >= MIND_SIZE) {
            paramadr = paramadr - MIND_SIZE;
        }
        return bot.mind[paramadr]; // возвращает число, следующее за выполняемой командой
    }

    //жжжжжжжжжжжжжжжжжжжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    // -- увеличение адреса команды   --------------
    //  in - bot, насколько прибавить адрес --
    /**
     * увеличение адреса команды
     * @param bot
     * @param a насколько прибавить адрес
     */
    void botIncCommandAddress(Bot bot, int a) {
        int paramadr = bot.adr + a;
        if (paramadr >= MIND_SIZE) {
            paramadr = paramadr - MIND_SIZE;
        }
        bot.adr = paramadr;
    }

    //жжжжжжжжжжжжжжжжжжжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    //---- косвенное увеличение адреса команды   --------------
    //---- in - номер bot, смещение до команды,  --------------
    //---- которая станет смещением              --------------
    /**
     * косвенное увеличение адреса команды
     * 
     * @param bot
     * @param a смещение до команды, которая станет смещением
     */
    void botIndirectIncCmdAddress(Bot bot, int a) {
        int paramadr = bot.adr + a;
        if (paramadr >= MIND_SIZE) {
            paramadr = paramadr - MIND_SIZE;
        }
        int bias = bot.mind[paramadr];
        botIncCommandAddress(bot, bias);
    }


    //жжжжжжжжжжжжжжжжжжжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    //=====  превращение бота в органику    ===========
    //=====  in - номер бота                ===========
    /**
     * превращение бота в органику
     * @param bot
     */
    void bot2Organic(Bot bot) {
        bot.alive = LV_ORGANIC_SINK;       // отметим в массиве bots[], что бот органика
        world.organicBorn(bot);            // T8: запомнить момент появления (для исчезновения органики)
        Bot pbot = bot.mprev;
        Bot nbot = bot.mnext;
        if (pbot != null){ pbot.mnext = null; } // удаление бота из многоклеточной цепочки
        if (nbot != null){ nbot.mprev = null; }
        bot.mprev = null;
        bot.mnext = null;
    }

    //жжжжжжжжжжжжжжжжжжжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    //========   нахожусь ли я в многоклеточной цепочке  =====
    //========   in - номер бота                         =====
    //========   out- 0 - нет, 1 - есть MPREV, 2 - есть MNEXT, 3 есть MPREV и MNEXT
    /**
     * нахожусь ли я в многоклеточной цепочке
     * 
     * @param bot
     * @return 0 - нет, 1 - есть MPREV, 2 - есть MNEXT, 3 есть MPREV и MNEXT
     */
    int isMulti(Bot bot) {
        int a = 0;
        if (bot.mprev != null) {
            a = 1;
        }
        if (bot.mnext != null) {
            a = a + 2;
        }
        return a;
    }

    //жжжжжжжжжжжжжжжжжжжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    //===== перемещает бота в нужную точку  ==============
    //===== без проверок                    ==============
    //===== in - номер бота и новые координаты ===========
    /**
     * перемещает бота в нужную точку без проверок 
     * 
     * @param bot
     * @param xt новые координаты x
     * @param yt новые координаты y
     */
    void moveBot(Bot bot, int xt, int yt) {
        world.matrix[xt][yt] = bot;
        world.matrix[bot.x][bot.y] = null;
        world.cellEmptied(bot.x, bot.y); // T8: разбудить органику над освободившейся клеткой
        bot.x = xt;
        bot.y = yt;
    }

    //жжжжжжжжжжжжжжжжжжжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    //=====   удаление бота        =============
    //=====  in - бот       =============
    /**
     * удаление бота
     * @param bot
     */
    public void deleteBot(Bot bot) {
        Bot pbot = bot.mprev;
        Bot nbot = bot.mnext;
        if (pbot != null){ pbot.mnext = null; } // удаление бота из многоклеточной цепочки
        if (nbot != null){ nbot.mprev = null; }
        bot.mprev = null;
        bot.mnext = null;
        world.matrix[bot.x][bot.y] = null; // удаление бота с карты
        world.cellEmptied(bot.x, bot.y);   // T8: разбудить органику над освободившейся клеткой
    }


    //=========================================================================================
    //============================       КОД КОМАНД   =========================================
    //=========================================================================================
    // ...  фотосинтез, этой командой забит геном первого бота     ...............
    // ...  бот получает энергию солнца в зависимости от глубины   ...............
    // ...  и количества минералов, накопленных ботом              ...............
    /**
     * фотосинтез, этой командой забит геном первого бота 
     * бот получает энергию солнца в зависимости от глубины
     * и количества минералов, накопленных ботом
     * 
     * @param bot
     */
    public void botEatSun(Bot bot) {
        int t;
        if (bot.mineral < 100) {
            t = 0;
        } else if (bot.mineral < 400) {
            t = 1;
        } else {
            t = 2;
        }
        int a = 0;
        if (bot.mprev != null) {
            a = a + 4;
        }
        if (bot.mnext != null) {
            a = a + 4;
        }
        WorldParams p = world.params;
        int sun = p.sunBase - (p.sunSlope * bot.y / world.height);
        if (world.sunScale != 1.0) sun = (int) Math.round(sun * world.sunScale); // сезоны (T10); без сезонов - целая арифметика как раньше
        int hlt = a + sun + t; // формула вычисления энергии ============================= сезоны (T10): солнечная часть умножается на world.sunScale
//        System.out.println(world.generation + ": " + bot.health + " + " + hlt);
        if (hlt > 0) {
            bot.health = bot.health + hlt;   // прибавляем полученную энергия к энергии бота
            goGreen(bot, hlt);                                     // бот от этого зеленеет
        }
    }


    // ...  преобразование минералов в энергию  ...............
    /**
     *  преобразование минералов в энергию
     * @param bot
     */
    public void botMineral2Energy(Bot bot) {
        WorldParams p = world.params;
        int max = p.mineralToEnergyMax;
        if (bot.mineral > max) {   // максимальное количество минералов, которые можно преобразовать в энергию = 100
            bot.mineral = bot.mineral - max;
            bot.health = bot.health + p.mineralToEnergyRate * max; // 1 минерал = 4 энергии
            goBlue(bot, max);  // бот от этого синеет
        } else {  // если минералов меньше 100, то все минералы переходят в энергию
            goBlue(bot, bot.mineral);
            bot.health = bot.health + p.mineralToEnergyRate * bot.mineral;
            bot.mineral = 0;
        }
    }

    //===========================  перемещение бота   ========================================
    /**
     * перемещение бота
     * @param bot ссылка на бота, 
     * @param direction направлелие
     * @param ra флажок(относительное или абсолютное направление)
     * @return
     */
    public int botMove(Bot bot, int direction, int ra) { // ссылка на бота, направлелие и флажок(относительное или абсолютное направление)
        // на выходе   2-пусто  3-стена  4-органика 5-бот 6-родня
        int xt;
        int yt;
        if (ra == 0) {          // вычисляем координату клетки, куда перемещается бот (относительное направление)
            xt = xFromVektorR(bot, direction);
            yt = yFromVektorR(bot, direction);
        } else {                // вычисляем координату клетки, куда перемещается бот (абсолютное направление)
            xt = xFromVektorA(bot, direction);
            yt = yFromVektorA(bot, direction);
        }
        if ((yt < 0) || (yt >= world.height)) {  // если там ... стена
            return 3;                       // то возвращаем 3
        }
        if (world.matrix[xt][yt] == null) {  // если клетка была пустая,
            moveBot(bot, xt, yt);    // то перемещаем бота
            return 2;                       // и функция возвращает 2
        }
        // осталось 2 варианта: ограника или бот
        if (world.matrix[xt][yt].alive <= LV_ORGANIC_SINK) { // если на клетке находится органика
            return 4;                       // то возвращаем 4
        }
        if (isRelative(bot, world.matrix[xt][yt]) == 1) {  // если на клетке родня
            return 6;                      // то возвращаем 6
        }
        return 5;                         // остался только один вариант - на клетке какой-то бот возвращаем 5
    }

    //============================    скушать другого бота или органику  ==========================================
    /**
     * скушать другого бота или органику
     * @param bot входе ссылка на бота
     * @param direction направлелие
     * @param ra флажок(относительное или абсолютное направление)
     * @return пусто - 2  стена - 3  органик - 4  бот - 5
     */
    int botEat(Bot bot, int direction, int ra) { // на входе ссылка на бота, направлелие и флажок(относительное или абсолютное направление)
        // на выходе пусто - 2  стена - 3  органик - 4  бот - 5
        WorldParams p = world.params;
        bot.health = bot.health - p.eatCost; // бот теряет на этом 4 энергии в независимости от результата
        if (world.fixedRules && bot.health < 0) { bot.health = 0; } // исправление T7: здоровье не уходит ниже нуля (отрицательное давало жертве лишние минералы)
        int xt;
        int yt;
        if (ra == 0) {  // вычисляем координату клетки, с которой хочет скушать бот (относительное направление)
            xt = xFromVektorR(bot, direction);
            yt = yFromVektorR(bot, direction);
        } else {        // вычисляем координату клетки, с которой хочет скушать бот (абсолютное направление)
            xt = xFromVektorA(bot, direction);
            yt = yFromVektorA(bot, direction);
        }
        if ((yt < 0) || (yt >= world.height)) {  // если там стена возвращаем 3
            return 3;
        }
        if (world.matrix[xt][yt] == null) {  // если клетка пустая возвращаем 2
            return 2;
        }
        // осталось 2 варианта: ограника или бот
        else if (world.matrix[xt][yt].alive <= LV_ORGANIC_SINK) {   // если там оказалась органика
            deleteBot(world.matrix[xt][yt]);                           // то удаляем её из списков
            bot.health = bot.health + p.organicEnergy; //здоровье увеличилось на 100
            goRed(bot, p.organicEnergy);                                     // бот покраснел
            return 4;                                               // возвращаем 4
        }
        //--------- дошли до сюда, значит впереди живой бот -------------------
        int min0 = bot.mineral;  // определим количество минералов у бота
        int min1 = world.matrix[xt][yt].mineral;  // определим количество минералов у потенциального обеда
        int hl = world.matrix[xt][yt].health;  // определим энергию у потенциального обеда
        // если у бота минералов больше
        if (min0 >= min1) {
            bot.mineral = min0 - min1; // количество минералов у бота уменьшается на количество минералов у жертвы
            // типа, стесал свои зубы о панцирь жертвы
            deleteBot(world.matrix[xt][yt]);          // удаляем жертву из списков
            int cl = p.preyEnergy + (hl / 2);           // количество энергии у бота прибавляется на 100+(половина от энергии жертвы)
            bot.health = bot.health + cl;
            goRed(bot, cl);                    // бот краснеет
            return 5;                              // возвращаем 5
        }
        //если у жертвы минералов больше ----------------------
        bot.mineral = 0; // то бот израсходовал все свои минералы на преодоление защиты
        min1 = min1 - min0;       // у жертвы количество минералов тоже уменьшилось
        // исправление T7: минералы жертвы вычитаются один раз (прежний код вычитал второй раз)
        world.matrix[xt][yt].mineral = world.fixedRules ? min1 : min1 - min0;       // перезаписали минералы жертве =========================ЗАПЛАТКА!!!!!!!!!!!!
        //------ если здоровья в 2 раза больше, чем минералов у жертвы  ------
        //------ то здоровьем проламываем минералы ---------------------------
        if (bot.health >= 2 * min1) {
            deleteBot(world.matrix[xt][yt]);         // удаляем жертву из списков
            int cl = p.preyEnergy + (hl / 2) - 2 * min1; // вычисляем, сколько энергии смог получить бот
            bot.health = bot.health + cl;
            if (cl < 0) { cl = 0; } //========================================================================================ЗАПЛАТКА!!!!!!!!!!! - энергия не должна быть отрицательной

            goRed(bot, cl);                   // бот краснеет
            return 5;                             // возвращаем 5
        }
        //--- если здоровья меньше, чем (минералов у жертвы)*2, то бот погибает от жертвы
        int victimLeft = min1 - (bot.health / 2);  // у жертвы минералы истраченны
        // исправление T7: минералы жертвы не становятся отрицательными
        world.matrix[xt][yt].mineral = world.fixedRules ? Math.max(victimLeft, 0) : victimLeft;
        bot.health = 0;  // здоровье уходит в ноль
        return 5;                       // возвращаем 5
    }

    //.======================  посмотреть ==================================================
    /**
     * посмотреть 
     * @param bot ссылка на бота
     * @param direction направлелие
     * @param ra флажок(относительное или абсолютное направление)
     * @return пусто - 2  стена - 3  органик - 4  бот - 5  родня - 6
     */
    int botSeeBots(Bot bot, int direction, int ra) { // на входе ссылка на бота, направлелие и флажок(относительное или абсолютное направление)
        // на выходе  пусто - 2  стена - 3  органик - 4  бот - 5  родня - 6
        int xt;
        int yt;
        if (ra == 0) {  // выясняем, есть ли что в этом  направлении (относительном)
            xt = xFromVektorR(bot, direction);
            yt = yFromVektorR(bot, direction);
        } else {       // выясняем, есть ли что в этом  направлении (абсолютном)
            xt = xFromVektorA(bot, direction);
            yt = yFromVektorA(bot, direction);
        }
        if (yt < 0 || yt >= world.height) {  // если там стена возвращаем 3
            return 3;
        } else if (world.matrix[xt][yt] == null) {  // если клетка пустая возвращаем 2
            return 2;
        } else if (world.matrix[xt][yt].alive <= LV_ORGANIC_SINK) { // если органика возвращаем 4
            return 4;
        } else if (isRelative(bot, world.matrix[xt][yt]) == 1) {  // если родня, то возвращаем 6
            return 6;
        } else { // если какой-то бот, то возвращаем 5
            return 5;
        }
    }


    //======== атака на геном соседа, меняем случайны ген случайным образом  ===============
    /**
     * атака на геном соседа, меняем случайны ген случайным образом
     * @param bot
     */
    void botGenAttack(Bot bot) {   // вычисляем кто у нас перед ботом (используется только относительное направление вперед)
        int xt = xFromVektorR(bot, 0);
        int yt = yFromVektorR(bot, 0);
        if ((yt >= 0) && (yt < world.height) && (world.matrix[xt][yt] != null)) {
            if (world.matrix[xt][yt].alive == LV_ALIVE) { // если там живой бот
                bot.health = bot.health - 10; // то атакуюий бот теряет на атаку 10 энергии
                if (bot.health > 0) {                    // если он при этом не умер
                	byte ma = (byte) world.getRandom().nextInt(MIND_SIZE);  // 0..63 // то у жертвы случайным образом меняется один ген
                	byte mc = (byte) world.getRandom().nextInt(MIND_SIZE);  // 0..63
                    world.matrix[xt][yt].mind[ma] = mc;
                }
            }
        }
    }


    //==========               поделится          ====================================================
    // =========  если у бота больше энергии или минералов, чем у соседа в заданном направлении  =====
    //==========  то бот делится излишками                                                       =====
    /**
     * поделится
     * если у бота больше энергии или минералов, чем у соседа в заданном направлении
     * то бот делится излишками
     * 
     * @param bot ссылка на бота
     * @param direction направлелие
     * @param ra флажок(относительное или абсолютное направление)
     * @return
     */
    int botCare(Bot bot, int direction, int ra) { // на входе ссылка на бота, направлелие и флажок(относительное или абсолютное направление)
        // на выходе стена - 2 пусто - 3 органика - 4 удачно - 5
        int xt;
        int yt;
        if (ra == 0) {  // определяем координаты для относительного направления
            xt = xFromVektorR(bot, direction);
            yt = yFromVektorR(bot, direction);
        } else {        // определяем координаты для абсолютного направления
            xt = xFromVektorA(bot, direction);
            yt = yFromVektorA(bot, direction);
        }
        if (yt < 0 || yt >= world.height) {  // если там стена возвращаем 3
            return 3;
        } else if (world.matrix[xt][yt] == null) {  // если клетка пустая возвращаем 2
            return 2;
        } else if (world.matrix[xt][yt].alive <= LV_ORGANIC_SINK) { // если органика возвращаем 4
            return 4;
        }
        //------- если мы здесь, то в данном направлении живой ----------
        int hlt0 = bot.health;         // определим количество энергии и минералов
        int hlt1 = world.matrix[xt][yt].health;  // у бота и его соседа
        int min0 = bot.mineral;
        int min1 = world.matrix[xt][yt].mineral;
        if (hlt0 > hlt1) {              // если у бота больше энергии, чем у соседа
            int hlt = (hlt0 - hlt1) / 2;   // то распределяем энергию поровну
            bot.health = bot.health - hlt;
            world.matrix[xt][yt].health = world.matrix[xt][yt].health + hlt;
        }
        if (min0 > min1) {              // если у бота больше минералов, чем у соседа
            int min = (min0 - min1) / 2;   // то распределяем их поровну
            bot.mineral = bot.mineral - min;
            world.matrix[xt][yt].mineral = world.matrix[xt][yt].mineral + min;
        }
        return 5;
    }


    //=================  отдать безвозместно, то есть даром    ==========
    /**
     * отдать безвозместно, то есть даром
     * @param bot ссылка на бота
     * @param direction направлелие
     * @param ra флажок(относительное или абсолютное направление)
     * @return стена - 2 пусто - 3 органика - 4 удачно - 5
     */
    int botGive(Bot bot, int direction, int ra) // на входе ссылка на бота, направлелие и флажок(относительное или абсолютное направление)
    {                         // на выходе стена - 2 пусто - 3 органика - 4 удачно - 5
        int xt;
        int yt;
        if (ra == 0) {  // определяем координаты для относительного направления
            xt = xFromVektorR(bot, direction);
            yt = yFromVektorR(bot, direction);
        } else {        // определяем координаты для абсолютного направления
            xt = xFromVektorA(bot, direction);
            yt = yFromVektorA(bot, direction);
        }
        if (yt < 0 || yt >= world.height) {  // если там стена возвращаем 3
            return 3;
        } else if (world.matrix[xt][yt] == null) {  // если клетка пустая возвращаем 2
            return 2;
        } else if (world.matrix[xt][yt].alive <= LV_ORGANIC_SINK) { // если органика возвращаем 4
            return 4;
        }
        //------- если мы здесь, то в данном направлении живой ----------
        int hlt0 = bot.health;  // бот отдает четверть своей энергии
        int hlt = hlt0 / 4;
        bot.health = hlt0 - hlt;
        world.matrix[xt][yt].health = world.matrix[xt][yt].health + hlt;

        int min0 = bot.mineral;  // бот отдает четверть своих минералов
        if (min0 > 3) {                 // только если их у него не меньше 4
            int min = min0 / 4;
            bot.mineral = min0 - min;
            world.matrix[xt][yt].mineral = world.matrix[xt][yt].mineral + min;
            int cap = world.params.mineralCap; // предел минералов из параметров мира (было зашито 999 = умолчание)
            if (world.matrix[xt][yt].mineral > cap) {
                world.matrix[xt][yt].mineral = cap;
            }
        }
        return 5;
    }


    //....................................................................
    // рождение нового бота делением
    /**
     * рождение нового бота делением
     */
    private void botDouble(Bot bot) {
        final WorldParams p = world.params;
        bot.health = bot.health - p.divisionCost;      // бот затрачивает 150 единиц энергии на создание копии
        if (bot.health <= 0) return; // если у него было меньше 150, то пора помирать

        int n = findEmptyDirection(bot);    // проверим, окружен ли бот
        if (n == 8) {                      // если бот окружен, то он в муках погибает
            bot.health = 0;
            return;
        }

        Bot newbot = new Bot(this.world);

        int xt = xFromVektorR(bot, n);   // координаты X и Y
        int yt = yFromVektorR(bot, n);

        System.arraycopy(bot.mind, 0, newbot.mind, 0, MIND_SIZE);

        SplittableRandom random = world.getRandom();
        if (random.nextDouble() < p.mutationChance) {     // в одном случае из четырех случайным образом меняем один случайный байт в геноме
            byte ma = (byte) random.nextInt(MIND_SIZE);  // 0..63
            byte mc = (byte) random.nextInt(MIND_SIZE);  // 0..63
            newbot.mind[ma] = mc;
        }

        newbot.adr = 0;                         // указатель текущей команды в новорожденном устанавливается в 0
        newbot.lastStepGeneration = world.generation; // новорожденный начинает ходить со следующего поколения
        newbot.x = xt;
        newbot.y = yt;

        newbot.health = bot.health / 2;   // забирается половина здоровья у предка
        bot.health = bot.health / 2;
        newbot.mineral = bot.mineral / 2; // забирается половина минералов у предка
        bot.mineral = bot.mineral / 2;

        newbot.alive = LV_ALIVE;             // отмечаем, что бот живой

        newbot.c_red = bot.c_red;   // цвет такой же, как у предка
        newbot.c_green = bot.c_green;   // цвет такой же, как у предка
        newbot.c_blue = bot.c_blue;   // цвет такой же, как у предка

        newbot.direction = random.nextInt(8);   // направление, куда повернут новорожденный, генерируется случайно

        world.matrix[xt][yt] = newbot;    // отмечаем нового бота в массиве matrix
    }

    // ======       рождение новой клетки многоклеточного    ==========================================
    /**
     * рождение новой клетки многоклеточного
     */
    private void botMulti(Bot bot) {
        Bot pbot = bot.mprev;    // ссылки на предыдущего и следущего в многоклеточной цепочке
        Bot nbot = bot.mnext;
        // если обе ссылки больше 0, то бот уже внутри цепочки
        if ((pbot != null) && (nbot != null)) return; // поэтому выходим без создания нового бота

        final WorldParams p = world.params;
        bot.health = bot.health - p.divisionCost; // бот затрачивает 150 единиц энергии на создание копии
        if (bot.health <= 0) return; // если у него было меньше 150, то пора помирать
        int n = findEmptyDirection(bot); // проверим, окружен ли бот

        if (n == 8) {  // если бот окружен, то он в муках погибает
            bot.health = 0;
            return;
        }
        Bot newbot = new Bot(this.world);

        int xt = xFromVektorR(bot, n);   // координаты X и Y
        int yt = yFromVektorR(bot, n);

        System.arraycopy(bot.mind, 0, newbot.mind, 0, MIND_SIZE);    // копируем геном в нового бота

        SplittableRandom random = world.getRandom();
        if (random.nextDouble() < p.mutationChance) {     // в одном случае из четырех случайным образом меняем один случайный байт в геноме
            byte ma = (byte) random.nextInt(MIND_SIZE);  // 0..63
            byte mc = (byte) random.nextInt(MIND_SIZE);  // 0..63
            newbot.mind[ma] = mc;
        }

        newbot.adr = 0;                         // указатель текущей команды в новорожденном устанавливается в 0
        newbot.lastStepGeneration = world.generation; // новорожденный начинает ходить со следующего поколения
        newbot.x = xt;
        newbot.y = yt;

        newbot.health = bot.health / 2;   // забирается половина здоровья у предка
        bot.health = bot.health / 2;
        newbot.mineral = bot.mineral / 2; // забирается половина минералов у предка
        bot.mineral = bot.mineral / 2;

        newbot.alive = LV_ALIVE;             // отмечаем, что бот живой

        newbot.c_red = bot.c_red;   // цвет такой же, как у предка
        newbot.c_green = bot.c_green;   // цвет такой же, как у предка
        newbot.c_blue = bot.c_blue;   // цвет такой же, как у предка

        newbot.direction = random.nextInt(8);   // направление, куда повернут новорожденный, генерируется случайно

        world.matrix[xt][yt] = newbot;    // отмечаем нового бота в массиве matrix

        if (nbot == null) {                      // если у бота-предка ссылка на следующего бота в многоклеточной цепочке пуста
            bot.mnext = newbot; // то вставляем туда новорожденного бота
            newbot.mprev = bot;    // у новорожденного ссылка на предыдущего указывает на бота-предка
            newbot.mnext = null;       // ссылка на следующего пуста, новорожденный бот является крайним в цепочке
        } else {                              // если у бота-предка ссылка на предыдущего бота в многоклеточной цепочке пуста
            bot.mprev = newbot; // то вставляем туда новорожденного бота
            newbot.mnext = bot;    // у новорожденного ссылка на следующего указывает на бота-предка
            newbot.mprev = null;       // ссылка на предыдущего пуста, новорожденный бот является крайним в цепочке
        }
    }


    //жжжжжжжжжжжжжжжжжжжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    //========   копится ли энергия            =====
    //========   in - номер бота                =====
    //========   out- 1 - да, 2 - нет           =====
    /**
     * копится ли энергия 
     * @param bot
     * @return 1 - да, 2 - нет
     */
    int isHealthGrow(Bot bot) {
        int t;
        if (bot.mineral < 100) {
            t = 0;
        } else {
            if (bot.mineral < 400) {
                t = 1;
            } else {
                t = 2;
            }
        }
        WorldParams p = world.params;
        int sun = (p.sunBase - 1) - (p.sunSlope * bot.y / world.height);
        if (world.sunScale != 1.0) sun = (int) Math.round(sun * world.sunScale); // сезоны (T10), как в botEatSun
        int hlt = sun + t; // на 1 меньше, чем в botEatSun (как и раньше: 10 против 11) // ====================================================== сезоны (T10): солнечная часть умножается на world.sunScale
        if (hlt >= 3) {
            return 1;
        } else {
            return 2;
        }
    }

    //жжжжжжжжжжжжжжжжжжжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    //========   родственники ли боты?              =====
    //========   in - номер 1 бота , номер 2 бота   =====
    //========   out- 0 - нет, 1 - да               =====
    /**
     * родственники ли боты?
     * @param bot0
     * @param bot1
     * @return 0 - нет, 1 - да
     */
    int isRelative(Bot bot0, Bot bot1) {
        if (bot1.alive != LV_ALIVE) {
            return 0;
        }
        // это горячее место: сравниваем геном по 8 байт за раз
        int dif = 0;    // счетчик несовпадений в геноме
        final int maxDiff = world.params.kinshipMaxDiff;
        for (int i = 0; i < MIND_SIZE; i += 8) {
            long d = (long) MIND_LONG.get(bot0.mind, i) ^ (long) MIND_LONG.get(bot1.mind, i);
            if (d != 0) {
                // в младшем бите каждого байта - признак, что байты различаются
                d |= d >>> 4;
                d |= d >>> 2;
                d |= d >>> 1;
                dif += Long.bitCount(d & 0x0101010101010101L);
                if (dif > maxDiff) {
                    return 0;
                } // если несовпадений в генеме больше 1
            }     // то боты не родственики
        }
        return 1;
    }

    //жжжжжжжжжжжжжжжжжжжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    //=== делаем бота более зеленым на экране         ======
    //=== in - номер бота, на сколько озеленить       ======
    /**
     *  делаем бота более зеленым на экране
     * @param bot
     * @param num номер бота, на сколько озеленить
     */
    void goGreen(Bot bot, int num) {  // добавляем зелени
        bot.c_green = bot.c_green + num;
        // исправление T7: проверка была "c_green + num > 255" уже после прибавления num (num учитывался дважды)
        if (bot.world.fixedRules ? bot.c_green > 255 : bot.c_green + num > 255) {
            bot.c_green = 255;
        }
        int nm = num / 2;
        // убавляем красноту
        bot.c_red = bot.c_red - nm;
        if (bot.c_red < 0) {
            bot.c_blue = bot.c_blue +  bot.c_red;
        }
        // убавляем синеву
        bot.c_blue = bot.c_blue - nm;
        if (bot.c_blue < 0 ) {
            bot.c_red = bot.c_red + bot.c_blue;
        }
        if (bot.c_red < 0) {
            bot.c_red = 0;
        }
        if (bot.c_blue < 0) {
            bot.c_blue = 0;
        }
    }

    //жжжжжжжжжжжжжжжжжжжхжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжжж
    //=== делаем бота более синим на экране         ======
    //=== in - номер бота, на сколько осинить       ======
    /**
     *  делаем бота более синим на экране
     * @param bot
     * @param num номер бота, на сколько осинить
     */
    void goBlue(Bot bot, int num) {  // добавляем синевы
        bot.c_blue = bot.c_blue + num;
        if (bot.c_blue > 255) {
            bot.c_blue = 255;
        }
        int nm = num / 2;
        // убавляем зелень
        bot.c_green = bot.c_green - nm;
        if (bot.c_green < 0 ) {
            bot.c_red = bot.c_red + bot.c_green;
        }
        // убавляем красноту
        bot.c_red = bot.c_red - nm;
        if (bot.c_red < 0) {
            bot.c_green = bot.c_green +  bot.c_red;
        }
        if (bot.c_red < 0) {
            bot.c_red = 0;
        }
        if (bot.c_green < 0) {
            bot.c_green = 0;
        }
    }

    /**
     *  делаем бота более красным на экране
     * @param bot
     * @param num номер бота, на сколько окраснить
     */
    void goRed(Bot bot, int num) {  // добавляем красноты
        bot.c_red = bot.c_red + num;
        if (bot.c_red > 255) {
            bot.c_red = 255;
        }
        int nm = num / 2;
        // убавляем зелень
        bot.c_green = bot.c_green - nm;
        if (bot.c_green < 0 ) {
            bot.c_blue = bot.c_blue + bot.c_green;
        }
        // убавляем синеву
        bot.c_blue = bot.c_blue - nm;
        if (bot.c_blue < 0) {
            bot.c_green = bot.c_green +  bot.c_blue;
        }
        if (bot.c_blue < 0) {
            bot.c_blue = 0;
        }
        if (bot.c_green < 0) {
            bot.c_green = 0;
        }
    }



	@Override
	public int getParam()
	{
		return this.botGetParam(this);
	}
	@Override
	public int getDirection()
	{
		return this.direction;
	}
	@Override
	public void setDirection(int newdrct)
	{
        if (newdrct >= 8)
            newdrct = newdrct - 8; // результат должен быть в пределах от 0 до 8
		this.direction	= newdrct;
	}
	@Override
	public void incCommandAddress(int i)
	{
		botIncCommandAddress(this, i);
	}
	@Override
	public void eatSun()
	{
		botEatSun(this);
	}
	@Override
	public void indirectIncCmdAddress(int a)
	{
		botIndirectIncCmdAddress(this, a);
	}
	@Override
	public int isMulti()
	{
		return isMulti(this);
	}
	@Override
	public int move(int drct, int i)
	{
		return this.botMove(this, drct, i);
	}
	@Override
	public int eat(int drct, int i)
	{
		return botEat(this, drct, i);
	}
	@Override
	public int seeBots(int drct, int i)
	{
		return botSeeBots(this, drct, i);
	}
	@Override
	public int care(int drct, int i)
	{
		return botCare(this, drct, i);
	}
	@Override
	public int give(int drct, int i)
	{
		return botGive(this, drct, i);
	}
	public int getY()
	{
		return y;
	}
	public int getHealth()
	{
		return health;
	}
	public int getMineral()
	{
		return mineral;
	}
	/** Обработчик команды (для инспектора и редактора генома); {@code null} - команды нет, это безусловный переход */
	public static IBotGeneController getGeneController(int command)
	{
		return command >= 0 && command < geneController.length ? geneController[command] : null;
	}
	@Override
	public void Double()
	{
		this.botDouble(this);
	}
	@Override
	public void multi()
	{
		this.botMulti(this);
	}
	@Override
	public int fullAroud()
	{
		return fullAroud(this);
	}
	@Override
	public int isHealthGrow()
	{
		return isHealthGrow(this);
	}
	@Override
	public void mineral2Energy()
	{
		botMineral2Energy(this);
	}
	@Override
	public void setMind(byte ma, byte mc)
	{
		this.mind[ma]=mc;
	}
	@Override
	public void genAttack()
	{
		this.botGenAttack(this);
		
	}
}