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