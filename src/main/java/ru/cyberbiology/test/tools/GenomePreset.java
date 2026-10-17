package ru.cyberbiology.test.tools;

import java.util.SplittableRandom;
import java.util.function.Function;

/**
 * Готовый геном для инструмента «Бот»: имя в списке и фабрика на 64 байта.
 * Фабрика вызывается в потоке мира (по разу на каждую размещаемую клетку), поэтому может брать числа
 * из генератора мира; она может вернуть {@code null} - тогда клетка пропускается (например, пустой буфер).
 *
 * Точка расширения для T12 (редактор генома): свои наборы добавляются через {@link ToolPalette#addPreset(GenomePreset)}.
 */
public record GenomePreset(String name, Function<SplittableRandom, byte[]> factory)
{
	/** Новый геном (64 байта) или {@code null}; вызывать в потоке мира */
	public byte[] create(SplittableRandom random)
	{
		return factory.apply(random);
	}

	@Override
	public String toString()
	{
		return name;
	}
}
