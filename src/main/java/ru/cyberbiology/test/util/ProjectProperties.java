package ru.cyberbiology.test.util;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Properties;

public class ProjectProperties extends Properties
{
	String fileName;
	public ProjectProperties(String fileName)
	{
		this.fileName	= fileName;
		this.load();
	}
    public void setFileDirectory(String name)
	{
		if(name==null)
			name="";
		if(name.length()>0&&!name.endsWith(File.separator))
			name+=File.separator;
		
    	this.setProperty("FileDirectory",name);
    	this.save();
	}
    public String getFileDirectory()
	{
    	return this.getProperty("FileDirectory", "");// пусто - текущая директория
	}
	/** Размер ячейки карты в пикселях (настройка отображения) */
	public int getCellSize()
	{
		try
		{
			return Integer.parseInt(this.getProperty("CellSize", "").trim());
		}catch (NumberFormatException e)
		{
			return ru.cyberbiology.test.World.DEFAULT_CELL_SIZE;
		}
	}
	public void setCellSize(int size)
	{
		this.setProperty("CellSize", Integer.toString(size));
		this.save();
	}
	public void load()
	{
		try (FileInputStream in = new FileInputStream(this.fileName))// поток закрываем, иначе файл остается заблокированным
		{
			this.loadFromXML(in);
		}catch (Exception e)
		{
			// TODO Auto-generated catch block
			//e.printStackTrace();
		}
	};
	public void save()
	{
    	try (FileOutputStream out = new FileOutputStream(this.fileName))
		{
			this.storeToXML(out, null);
		}catch (Exception e)
		{
			// TODO Auto-generated catch block
			e.printStackTrace();
		}
	}
}