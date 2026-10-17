package ru.cyberbiology.test.tools;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import ru.cyberbiology.test.Bot;

/**
 * Буфер генома: сюда копирует инструмент «Копировать геном», отсюда берет набор «Из буфера».
 * Хранит неизменяемую копию (массив никогда не правится на месте), поэтому читать его можно из любого потока.
 * Слушатели вызываются в потоке, который вызвал {@link #set}/{@link #clear} (обычно EDT).
 *
 * Точка расширения для T12: редактор генома читает {@link #get()} и сохраняет результат через {@link #set}.
 */
public final class GenomeBuffer
{
	private volatile byte[] genome;
	private volatile String source = "";
	private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

	/** Копия генома из буфера или {@code null}, если буфер пуст */
	public byte[] get()
	{
		byte[] g = genome;
		return g == null ? null : g.clone();
	}

	public boolean isEmpty()
	{
		return genome == null;
	}

	/** Откуда взят геном, для подписи («бот (12, 40)»); пустая строка, если буфер пуст */
	public String getSource()
	{
		return source;
	}

	/** Кладет копию генома (ровно {@link Bot#MIND_SIZE} байт) в буфер */
	public void set(byte[] newGenome, String newSource)
	{
		if (newGenome == null || newGenome.length != Bot.MIND_SIZE)
			throw new IllegalArgumentException("Геном должен быть из " + Bot.MIND_SIZE + " байт");
		genome = newGenome.clone();
		source = newSource == null ? "" : newSource;
		fire();
	}

	public void clear()
	{
		genome = null;
		source = "";
		fire();
	}

	public void addListener(Runnable listener)
	{
		listeners.add(listener);
	}

	/** Набор «Из буфера»: каждый раз отдает копию текущего содержимого ({@code null}, если буфер пуст) */
	public GenomePreset asPreset()
	{
		return new GenomePreset("Из буфера", random -> get());
	}

	private void fire()
	{
		for (Runnable listener : listeners)
			listener.run();
	}
}
