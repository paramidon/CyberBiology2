package ru.cyberbiology.test;

import java.util.List;
import java.util.Properties;
import java.util.function.ToDoubleFunction;

/**
 * Параметры правил мира (вынесенные «магические числа»). Значения по умолчанию
 * точно воспроизводят прежнее поведение симуляции.
 *
 * Класс не зависит от UI и файла настроек: {@link #load(Properties)} / {@link #store(Properties)}
 * работают с любым {@link Properties}, поэтому мир без окна (тесты, бенчмарк) использует
 * {@link #defaults()}.
 *
 * Объект мира хранит текущие параметры в поле {@code World.params}; бот читает их оттуда
 * (в горячем пути - один раз за ход в локальную переменную). Поэтому параметры нельзя менять
 * «на месте» во время работы мира: из UI создается копия и подставляется через
 * {@code world.enqueue(w -> w.setParams(copy))}, т.е. между поколениями.
 */
public final class WorldParams
{
	/** Префикс ключей в properties.xml */
	public static final String KEY_PREFIX = "world.";

	// ---------------------------- параметры ----------------------------
	/** Плата энергией за каждый ход бота */
	public int stepCost = 3;
	/** Выше какого здоровья бот делится */
	public int divisionThreshold = 999;
	/** Сколько энергии стоит деление (и рост многоклеточного) */
	public int divisionCost = 150;
	/** Вероятность мутации одного байта генома при рождении потомка */
	public double mutationChance = 0.25;
	/** Максимальное число различающихся генов у «родни» */
	public int kinshipMaxDiff = 1;

	/** Энергия солнца у поверхности: {@code sunBase - sunSlope * y / height + бонус минералов} */
	public int sunBase = 11;
	/** Как быстро солнце слабеет с глубиной (см. {@link #sunBase}) */
	public int sunSlope = 15;

	/**
	 * Сезоны: солнце колеблется, {@code sun(t) = 1 + seasonAmplitude * sin(2*pi*t/seasonPeriod)}, где t - номер поколения.
	 * Множитель действует на солнечную часть энергии фотосинтеза ({@link #sunScale(int)}). Выключено по умолчанию.
	 */
	public boolean seasons = false;
	/** Амплитуда колебаний солнца, 0..1 (см. {@link #seasons}) */
	public double seasonAmplitude = 0.5;
	/** Период колебаний в поколениях (см. {@link #seasons}) */
	public int seasonPeriod = 2000;

	/** Минералы начинают копиться ниже {@code height / den * num}; три зоны: +1 в каждой нижней */
	public int mineralBand1Num = 1;
	public int mineralBand1Den = 2;
	public int mineralBand2Num = 4;
	public int mineralBand2Den = 6;
	public int mineralBand3Num = 5;
	public int mineralBand3Den = 6;
	/** Сколько минералов прибавляется за ход в каждой зоне */
	public int mineralGain = 1;
	/** Предел минералов у бота */
	public int mineralCap = 999;

	/** Энергия за съеденную органику */
	public int organicEnergy = 100;
	/** Базовая энергия за съеденного бота (плюс половина его здоровья) */
	public int preyEnergy = 100;
	/** Плата энергией за попытку съесть */
	public int eatCost = 4;

	/** Сколько энергии дает один минерал при превращении */
	public int mineralToEnergyRate = 4;
	/** Сколько минералов максимум превращается за одну команду */
	public int mineralToEnergyMax = 100;

	/**
	 * Органика (T8): упёршаяся во что-то тонущая органика переходит в {@code LV_ORGANIC_HOLD} и перестает
	 * обрабатываться каждое поколение; просыпается, когда клетка под ней освобождается. Результат симуляции
	 * тот же, что без флага (органика только падает вниз и больше ничего не делает), флаг нужен для сравнения скорости.
	 */
	public boolean organicHold = true;
	/**
	 * Через сколько поколений после появления органика исчезает; 0 - не исчезает (по умолчанию).
	 * При исчезновении клетка становится пустой, а минералы органики пропадают (никому не передаются).
	 */
	public int organicLifetime = 0;
	/**
	 * Чередовать порядок обхода по x: на нечетных поколениях справа налево (убирает перекос, при котором
	 * левые клетки всегда ходят первыми). Выключено по умолчанию. По y порядок всегда сверху вниз.
	 */
	public boolean scanAlternate = false;

	// ---------------------------- описание для файла и диалога ----------------------------

	/** Описание одного параметра: ключ, подпись, границы, доступ. */
	public record Spec(String key, String label, String hint, double min, double max, boolean integer,
			ToDoubleFunction<WorldParams> getter, Setter setter)
	{
		public interface Setter
		{
			void set(WorldParams p, double value);
		}
	}

	private static Spec i(String key, String label, String hint, int min, int max, ToDoubleFunction<WorldParams> g,
			Spec.Setter s)
	{
		return new Spec(key, label, hint, min, max, true, g, s);
	}

	/** Все параметры в порядке показа в диалоге. */
	public static final List<Spec> SPECS = List.of(
			i("stepCost", "Плата энергией за ход", "по умолчанию 3", 0, 100, p -> p.stepCost, (p, v) -> p.stepCost = (int) v),
			i("divisionThreshold", "Порог деления (здоровье >)", "по умолчанию 999", 1, 100000, p -> p.divisionThreshold,
					(p, v) -> p.divisionThreshold = (int) v),
			i("divisionCost", "Цена деления (энергия)", "по умолчанию 150", 0, 100000, p -> p.divisionCost,
					(p, v) -> p.divisionCost = (int) v),
			new Spec("mutationChance", "Шанс мутации при рождении", "0..1, по умолчанию 0,25", 0, 1, false,
					p -> p.mutationChance, (p, v) -> p.mutationChance = v),
			i("kinshipMaxDiff", "Родня: макс. различий в генах", "по умолчанию 1", 0, 64, p -> p.kinshipMaxDiff,
					(p, v) -> p.kinshipMaxDiff = (int) v),
			i("sunBase", "Солнце у поверхности", "по умолчанию 11", 0, 1000, p -> p.sunBase, (p, v) -> p.sunBase = (int) v),
			i("sunSlope", "Ослабление солнца с глубиной", "по умолчанию 15", 0, 1000, p -> p.sunSlope,
					(p, v) -> p.sunSlope = (int) v),
			i("seasons", "Сезоны: солнце колеблется (1 - вкл., 0 - выкл.)", "по умолчанию 0 (выкл.)", 0, 1,
					p -> p.seasons ? 1 : 0, (p, v) -> p.seasons = v >= 0.5),
			new Spec("seasonAmplitude", "Сезоны: амплитуда колебаний", "0..1, по умолчанию 0,5", 0, 1, false,
					p -> p.seasonAmplitude, (p, v) -> p.seasonAmplitude = v),
			i("seasonPeriod", "Сезоны: период (поколений)", "по умолчанию 2000", 1, 1000000, p -> p.seasonPeriod,
					(p, v) -> p.seasonPeriod = (int) v),
			i("mineralBand1Num", "Минералы, 1-я зона: числитель", "по умолчанию 1 (глубже 1/2 высоты)", 0, 1000,
					p -> p.mineralBand1Num, (p, v) -> p.mineralBand1Num = (int) v),
			i("mineralBand1Den", "Минералы, 1-я зона: знаменатель", "по умолчанию 2", 1, 1000, p -> p.mineralBand1Den,
					(p, v) -> p.mineralBand1Den = (int) v),
			i("mineralBand2Num", "Минералы, 2-я зона: числитель", "по умолчанию 4 (глубже 4/6 высоты)", 0, 1000,
					p -> p.mineralBand2Num, (p, v) -> p.mineralBand2Num = (int) v),
			i("mineralBand2Den", "Минералы, 2-я зона: знаменатель", "по умолчанию 6", 1, 1000, p -> p.mineralBand2Den,
					(p, v) -> p.mineralBand2Den = (int) v),
			i("mineralBand3Num", "Минералы, 3-я зона: числитель", "по умолчанию 5 (глубже 5/6 высоты)", 0, 1000,
					p -> p.mineralBand3Num, (p, v) -> p.mineralBand3Num = (int) v),
			i("mineralBand3Den", "Минералы, 3-я зона: знаменатель", "по умолчанию 6", 1, 1000, p -> p.mineralBand3Den,
					(p, v) -> p.mineralBand3Den = (int) v),
			i("mineralGain", "Минералов за ход в каждой зоне", "по умолчанию 1", 0, 1000, p -> p.mineralGain,
					(p, v) -> p.mineralGain = (int) v),
			i("mineralCap", "Предел минералов у бота", "по умолчанию 999", 0, 100000, p -> p.mineralCap,
					(p, v) -> p.mineralCap = (int) v),
			i("organicEnergy", "Энергия за съеденную органику", "по умолчанию 100", 0, 100000, p -> p.organicEnergy,
					(p, v) -> p.organicEnergy = (int) v),
			i("preyEnergy", "Энергия за съеденного бота (+½ его здоровья)", "по умолчанию 100", 0, 100000,
					p -> p.preyEnergy, (p, v) -> p.preyEnergy = (int) v),
			i("eatCost", "Плата энергией за попытку съесть", "по умолчанию 4", 0, 1000, p -> p.eatCost,
					(p, v) -> p.eatCost = (int) v),
			i("mineralToEnergyRate", "Энергии за 1 минерал", "по умолчанию 4", 0, 1000, p -> p.mineralToEnergyRate,
					(p, v) -> p.mineralToEnergyRate = (int) v),
			i("mineralToEnergyMax", "Макс. минералов в энергию за раз", "по умолчанию 100", 0, 100000,
					p -> p.mineralToEnergyMax, (p, v) -> p.mineralToEnergyMax = (int) v),
			i("organicHold", "Органика: не обсчитывать лежащую (1 - вкл., 0 - выкл.)", "по умолчанию 1 (вкл.), на результат не влияет", 0,
					1, p -> p.organicHold ? 1 : 0, (p, v) -> p.organicHold = v >= 0.5),
			i("organicLifetime", "Органика: срок жизни (поколений, 0 - вечная)", "по умолчанию 0 (не исчезает)", 0, 100000000,
					p -> p.organicLifetime, (p, v) -> p.organicLifetime = (int) v),
			i("scanAlternate", "Обход мира: менять направление по x (1 - вкл., 0 - выкл.)", "по умолчанию 0 (выкл.)", 0, 1,
					p -> p.scanAlternate ? 1 : 0, (p, v) -> p.scanAlternate = v >= 0.5));

	// ---------------------------- создание, копирование, файл ----------------------------

	/** Параметры по умолчанию (прежние правила). */
	public static WorldParams defaults()
	{
		return new WorldParams();
	}

	/**
	 * Множитель солнца для поколения {@code generation}: {@code 1 + A*sin(2*pi*t/period)}.
	 * При выключенных сезонах всегда 1.0, поэтому мир ведет себя точно как раньше.
	 * Мир вызывает это один раз за поколение (см. {@code World.sunScale}), а не для каждого бота.
	 */
	public double sunScale(int generation)
	{
		if (!seasons)
			return 1.0;
		int period = Math.max(1, seasonPeriod);
		return 1.0 + seasonAmplitude * Math.sin(2 * Math.PI * (generation % period) / period);
	}

	public WorldParams copy()
	{
		WorldParams c = new WorldParams();
		for (Spec s : SPECS)
			s.setter().set(c, s.getter().applyAsDouble(this));
		return c;
	}

	/** Приводит все значения к допустимым границам (изменяет объект и возвращает его). */
	public WorldParams clamp()
	{
		for (Spec s : SPECS)
		{
			double v = s.getter().applyAsDouble(this);
			if (Double.isNaN(v))
				v = s.min();
			s.setter().set(this, Math.min(s.max(), Math.max(s.min(), v)));
		}
		return this;
	}

	/**
	 * Читает параметры из настроек. Отсутствующие или испорченные значения остаются
	 * по умолчанию; значения вне границ приводятся к границам. {@code props == null} - умолчания.
	 */
	public static WorldParams load(Properties props)
	{
		WorldParams p = new WorldParams();
		if (props == null)
			return p;
		for (Spec s : SPECS)
		{
			String text = props.getProperty(KEY_PREFIX + s.key());
			if (text == null)
				continue;
			try
			{
				s.setter().set(p, Double.parseDouble(text.trim().replace(',', '.')));
			} catch (NumberFormatException e)
			{
				// испорченное значение - оставляем умолчание
			}
		}
		return p.clamp();
	}

	/** Записывает параметры в настройки (файл сохраняет вызывающий). */
	public void store(Properties props)
	{
		for (Spec s : SPECS)
		{
			double v = s.getter().applyAsDouble(this);
			props.setProperty(KEY_PREFIX + s.key(), s.integer() ? Long.toString(Math.round(v)) : Double.toString(v));
		}
	}

	public boolean sameAs(WorldParams other)
	{
		for (Spec s : SPECS)
			if (s.getter().applyAsDouble(this) != s.getter().applyAsDouble(other))
				return false;
		return true;
	}

	@Override
	public String toString()
	{
		StringBuilder b = new StringBuilder("WorldParams{");
		for (Spec s : SPECS)
			b.append(s.key()).append('=').append(s.getter().applyAsDouble(this)).append(' ');
		return b.append('}').toString();
	}
}
