package ru.cyberbiology.test.stats;

/**
 * Одна точка статистики мира (снимается один раз за кадр на потоке мира).
 *
 * Доли хищников/фотосинтетиков/минеральщиков считаются от числа живых ботов и в сумме дают 1
 * (при нулевой популяции - все три равны 0).
 *
 * @param generation       номер поколения
 * @param population       живых ботов
 * @param organic          клеток с органикой
 * @param avgHealth        средняя энергия живого бота
 * @param avgMineral       среднее число минералов живого бота
 * @param distinctGenomes  число различных геномов среди живых ботов
 * @param predatorShare    доля «хищников» (доминирует красный канал)
 * @param plantShare       доля фотосинтетиков (доминирует зеленый канал)
 * @param mineralShare     доля «минеральщиков» (доминирует синий канал)
 */
public record StatsSample(int generation, int population, int organic, double avgHealth, double avgMineral,
		int distinctGenomes, double predatorShare, double plantShare, double mineralShare)
{
}
