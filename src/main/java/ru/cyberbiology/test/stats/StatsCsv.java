package ru.cyberbiology.test.stats;

import java.io.IOException;
import java.io.Writer;
import java.util.Locale;

/**
 * Экспорт статистики в CSV: разделитель - запятая, десятичная точка, заголовок на латинице
 * (чтобы файл одинаково читали Excel/pandas/gnuplot). Перевод строки - '\n'.
 */
public final class StatsCsv
{
	public static final String HEADER = "generation,population,organic,avg_health,avg_mineral,distinct_genomes,"
			+ "predator_share,plant_share,mineral_share";

	private StatsCsv()
	{
	}

	public static void write(StatsSample[] samples, Writer out) throws IOException
	{
		out.write(HEADER);
		out.write('\n');
		for (StatsSample s : samples)
		{
			out.write(String.format(Locale.ROOT, "%d,%d,%d,%.3f,%.3f,%d,%.5f,%.5f,%.5f\n", s.generation(),
					s.population(), s.organic(), s.avgHealth(), s.avgMineral(), s.distinctGenomes(),
					s.predatorShare(), s.plantShare(), s.mineralShare()));
		}
	}
}
