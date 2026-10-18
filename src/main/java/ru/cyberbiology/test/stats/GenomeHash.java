package ru.cyberbiology.test.stats;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;

/**
 * 64-битный хеш генома бота. Одинаковые геномы дают одинаковый хеш; используется
 * для подсчета различных геномов и для раскраски ViewLineage.
 */
public final class GenomeHash
{
	private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);

	private GenomeHash()
	{
	}

	/** Хеш массива байт (любой длины; для генома из 64 байт - 8 чтений по 8 байт). */
	public static long of(byte[] genome)
	{
		return of(genome, 0, genome.length);
	}

	/** Хеш участка массива: {@code length} байт с {@code offset} (геном клетки мира - в общем массиве {@code Cells.mind}). */
	public static long of(byte[] data, int offset, int length)
	{
		long h = 0x9E3779B97F4A7C15L ^ length;
		int words = length >> 3;
		for (int i = 0; i < words; i++)
		{
			long w = (long) LONGS.get(data, offset + (i << 3));
			h = mix(h ^ w) + 0x9E3779B97F4A7C15L;
		}
		for (int i = words << 3; i < length; i++) // хвост, если длина не кратна 8
			h = mix(h ^ data[offset + i]) + 0x9E3779B97F4A7C15L;
		return mix(h);
	}

	/** Финализатор splitmix64: хорошо перемешивает биты. */
	static long mix(long z)
	{
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}
}
