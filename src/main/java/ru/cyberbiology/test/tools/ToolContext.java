package ru.cyberbiology.test.tools;

import ru.cyberbiology.test.World;

/** Что палитра дает инструментам. Все методы - только из EDT. */
public interface ToolContext
{
	/** Мир (создается при первом обращении, если его еще нет) */
	World world();

	/** Буфер генома («Копировать геном» кладет, набор «Из буфера» берет) */
	GenomeBuffer buffer();

	/** Выбранный сейчас набор генома для инструмента «Бот» */
	GenomePreset preset();

	/** Набор «Из буфера» (тот же объект, что стоит в списке наборов) */
	GenomePreset bufferPreset();

	/** Выбрать набор в списке (например, «Из буфера» после копирования) */
	void usePreset(GenomePreset preset);

	/** Панель осмотра; {@link #showInspector()} открывает ее вкладку */
	InspectPanel inspector();

	void showInspector();

	/** Короткое сообщение пользователю в панели инструментов (пустая строка - убрать) */
	void hint(String text);
}
