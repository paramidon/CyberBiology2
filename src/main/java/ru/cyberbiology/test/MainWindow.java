package ru.cyberbiology.test;


import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Image;
import java.awt.Point;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;

import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.ButtonGroup;
import javax.swing.InputMap;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.JToolBar;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
// Тест
// Основной класс программы.
import javax.swing.WindowConstants;
import javax.swing.filechooser.FileNameExtensionFilter;

import ru.cyberbiology.test.prototype.IWindow;
import ru.cyberbiology.test.prototype.gene.IBotGeneController;
import ru.cyberbiology.test.prototype.view.IView;
import ru.cyberbiology.test.record.v0.SnapshotReader;
import ru.cyberbiology.test.stats.StatsCollector;
import ru.cyberbiology.test.stats.StatsWindow;
import ru.cyberbiology.test.util.ProjectProperties;
import ru.cyberbiology.test.view.LegendPanel;
import ru.cyberbiology.test.view.MapOverlay;
import ru.cyberbiology.test.view.ViewBasic;
import ru.cyberbiology.test.view.ViewLineage;
import ru.cyberbiology.test.view.ViewMultiCell;

public class MainWindow extends JFrame implements IWindow
{
	JMenuItem runItem;

	 public static MainWindow window;

	public static final int BOTW	= World.BOTW;
	public static final int BOTH	= World.BOTH;

    public World world;

    public JLabel generationLabel = new JLabel(" Generation: 0 ");
    public JLabel populationLabel = new JLabel(" Population: 0 ");
    public JLabel organicLabel = new JLabel(" Organic: 0 ");

    public JLabel recorderBufferLabel = new JLabel("");
    public JLabel memoryLabel = new JLabel("");

    public JLabel frameSavedCounterLabel = new JLabel("");
    public JLabel frameSkipSizeLabel = new JLabel("");
    public JLabel seedLabel = new JLabel("");
    /** уровень солнца при сезонах (T10); виден только при включенных сезонах */
    public JLabel sunLabel = new JLabel("");

    /** Множители скорости относительно {@link World#BASE_GPS}: ×1, ×2, ×4, ×8, ×16, ×32 и {@link #SPEED_MAX} (без ограничения) */
    static final int[] SPEEDS = {1, 2, 4, 8, 16, 32, 0};
    /** Значение в {@link #SPEEDS}, означающее «без ограничения» (кнопка «Макс») */
    static final int SPEED_MAX = 0;
    /** Скорость при запуске: ×16 (960 пок./с) - примерно как была старая стандартная скорость */
    static final int DEFAULT_SPEED_INDEX = 4;
    /** Выбранная скорость (индекс в {@link #SPEEDS}); хранится в окне, чтобы действовала и до создания мира. Только EDT. */
    int speedIndex = DEFAULT_SPEED_INDEX;
    /** Клавиша Space сейчас удерживается: повторы автоповтора игнорируем до отпускания. Только EDT. */
    boolean spaceDown = false;
    JButton pauseButton = new JButton("Запустить");
    JButton stepButton = new JButton("Шаг");
    JToggleButton[] speedButtons = new JToggleButton[SPEEDS.length];
    JLabel actualGpsLabel = new JLabel();
    /** буфер для отрисовки ботов */
    public volatile Image buffer	= null;
    /** актуальный отрисовщик*/
    volatile IView	view;
    /** Перечень возможных отрисовщиков*/
    IView[]  views = new IView[]
		{
			new ViewBasic(),
			new ViewMultiCell(),
			new ViewLineage()
		};
    /** статистика мира (кольцевой буфер) и ее окно; точки снимает поток мира в paint() */
    final StatsCollector stats = new StatsCollector();
    StatsWindow statsWindow;
    JMenuItem recordItem;
    JMenuItem snapShotItem;
    public JPanel paintPanel = new JPanel()
    {
    	public void paint(Graphics g)
    	{
    		g.drawImage(buffer, 0, 0, null);
    		if(overlay!=null) overlay.paint(g);// T4: зоны и рамка под курсором поверх карты
    	};
    };
    ProjectProperties properties;
    public MainWindow()
    {
    	window	= this;
		properties	= new ProjectProperties("properties.xml");


        setTitle("CyberBiologyTest 1.0.0");
        setSize(new Dimension(1800, 900));
        Dimension sSize = Toolkit.getDefaultToolkit().getScreenSize(), fSize = getSize();
        if (fSize.height > sSize.height) { fSize.height = sSize.height; }
        if (fSize.width  > sSize.width)  { fSize.width = sSize.width; }
        //setLocation((sSize.width - fSize.width)/2, (sSize.height - fSize.height)/2);
        setSize(new Dimension(sSize.width, sSize.height));


        // закрытие окна обрабатываем сами, чтобы корректно завершить запись
        setDefaultCloseOperation (WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter()
        {
        	@Override
        	public void windowClosing(WindowEvent e)
        	{
        		exit();
        	}
        });

        Container container = getContentPane();

        container.setLayout(new BorderLayout());// у этого лейаута приятная особенность - центральная часть растягивается автоматически
        container.add(paintPanel, BorderLayout.CENTER);// добавляем нашу карту в центр
        container.add(createSpeedToolBar(), BorderLayout.NORTH);
        installHotkeys();


        JPanel statusPanel = new JPanel(new FlowLayout());
        statusPanel.setLayout(new FlowLayout(FlowLayout.LEFT));
        statusPanel.setBorder(BorderFactory.createLoweredBevelBorder());
        container.add(statusPanel, BorderLayout.SOUTH);

        generationLabel.setPreferredSize(new Dimension(140, 18));
        generationLabel.setBorder(BorderFactory.createLoweredBevelBorder());
        statusPanel.add(generationLabel);

        populationLabel.setPreferredSize(new Dimension(140, 18));
        populationLabel.setBorder(BorderFactory.createLoweredBevelBorder());
        statusPanel.add(populationLabel);

        organicLabel.setPreferredSize(new Dimension(140, 18));
        organicLabel.setBorder(BorderFactory.createLoweredBevelBorder());
        statusPanel.add(organicLabel);

        memoryLabel.setPreferredSize(new Dimension(140, 18));
        memoryLabel.setBorder(BorderFactory.createLoweredBevelBorder());
        statusPanel.add(memoryLabel);

        recorderBufferLabel.setPreferredSize(new Dimension(140, 18));
        recorderBufferLabel.setBorder(BorderFactory.createLoweredBevelBorder());
        statusPanel.add(recorderBufferLabel);

        frameSavedCounterLabel.setPreferredSize(new Dimension(140, 18));
        frameSavedCounterLabel.setBorder(BorderFactory.createLoweredBevelBorder());
        statusPanel.add(frameSavedCounterLabel);

        frameSkipSizeLabel.setPreferredSize(new Dimension(140, 18));
        frameSkipSizeLabel.setBorder(BorderFactory.createLoweredBevelBorder());
        statusPanel.add(frameSkipSizeLabel);

        seedLabel.setPreferredSize(new Dimension(180, 18));
        seedLabel.setBorder(BorderFactory.createLoweredBevelBorder());
        statusPanel.add(seedLabel);

        sunLabel.setPreferredSize(new Dimension(140, 18));
        sunLabel.setBorder(BorderFactory.createLoweredBevelBorder());
        sunLabel.setVisible(false);
        statusPanel.add(sunLabel);

        paintPanel.addMouseListener(new CustomListener());
        installLegend(container);

        JMenuBar menuBar = new JMenuBar();

        JMenu fileMenu = new JMenu("File");
        addWorldMenuItems(fileMenu);

        runItem = new JMenuItem("Запустить");
        fileMenu.add(runItem);
        runItem.addActionListener(new ActionListener()
        {
            public void actionPerformed(ActionEvent e)
            {
            	togglePauseAction();
            }
        });
        snapShotItem = new JMenuItem("Сделать снимок");
        fileMenu.add(snapShotItem);
        snapShotItem.addActionListener(new ActionListener()
        {
            public void actionPerformed(ActionEvent e)
            {
            	ensureWorld();
            	// снимок делает поток мира между поколениями, поэтому он согласован и паузы не требует
            	world.enqueueRead(World::makeSnapShot);
            }
        });

        recordItem = new JMenuItem("Начать запись");
        fileMenu.add(recordItem);

        recordItem.addActionListener(new ActionListener()
        {
            public void actionPerformed(ActionEvent e)
            {
            	ensureWorld();
            	if(!world.isRecording())
            	{
            		world.startRecording();
            		recordItem.setText("Сохранить запись");
            	}else
            	{
            		recordItem.setText("Начать запись");
            		world.stopRecording();
            	}
            }
        });
        JMenuItem openItem = new JMenuItem("Открыть плеер");
        fileMenu.add(openItem);
        openItem.addActionListener(new ActionListener()
        {
            public void actionPerformed(ActionEvent e)
            {
            	new PlayerWindow();
            }
        });

        fileMenu.addSeparator();

        JMenuItem optionItem = new JMenuItem("Настройки");
        fileMenu.add(optionItem);
        optionItem.addActionListener(new ActionListener()
        {
            public void actionPerformed(ActionEvent e)
            {
            	showPropertyDialog();

            }
        });


        JMenuItem paramsItem = new JMenuItem("Параметры мира...");
        fileMenu.add(paramsItem);
        paramsItem.addActionListener(e -> WorldParamsDialog.show(this));

        fileMenu.addSeparator();

        JMenuItem exitItem = new JMenuItem("Выйти");
        fileMenu.add(exitItem);

        exitItem.addActionListener(new ActionListener()
        {
            public void actionPerformed(ActionEvent e)
            {
            	exit();
            }
        });

        menuBar.add(fileMenu);


        JMenu ViewMenu = new JMenu("Вид");
        menuBar.add(ViewMenu);

        JMenuItem item;
        for(int i=0;i<views.length;i++)
        {
        	item = new JMenuItem(views[i].getName());
        	ViewMenu.add(item);
            item.addActionListener(new ViewMenuActionListener(this, views[i]));
        }

        ViewMenu.addSeparator();
        JMenuItem statsItem = new JMenuItem("Статистика…");
        ViewMenu.add(statsItem);
        statsItem.addActionListener(e -> showStatsWindow());

        this.setJMenuBar(menuBar);

        view = views[0];
        refreshControls();
        this.pack();
        this.setVisible(true);
        setExtendedState(MAXIMIZED_BOTH);

        String tmp = this.getFileDirectory();
        if(tmp==null||tmp.length()==0)
        	showPropertyDialog();
    }
    /** Панель легенды справа (T4); показывает легенду текущего вида */
    final LegendPanel legendPanel = new LegendPanel();
    /** Зоны и рамка клетки под курсором поверх карты (T4); создается в {@link #installLegend} */
    MapOverlay overlay;
    final JLabel hoverLabel = new JLabel();
    /**
     * T4: подключает легенду, кнопки «Легенда»/«Зоны» и координаты клетки под курсором в панель инструментов (NORTH).
     * Вызывать после ее создания. Вызывать в EDT.
     */
    void installLegend(Container container)
    {
    	BorderLayout layout = (BorderLayout) container.getLayout();
    	overlay = new MapOverlay(paintPanel, () -> world, hoverLabel);
    	hoverLabel.setPreferredSize(new Dimension(280, 18));

    	JToggleButton legendButton = new JToggleButton("Легенда", true);
    	legendButton.setFocusable(false);
    	legendButton.setToolTipText("Показать / скрыть панель легенды");
    	legendButton.addActionListener(e ->
    	{
    		legendPanel.setVisible(legendButton.isSelected());
    		container.validate();// карта стала шире/уже: сначала раскладка, потом перерисовка в новый размер
    		if(world!=null)
    			world.requestPaint();
    	});
    	JToggleButton zonesButton = new JToggleButton("Зоны");
    	zonesButton.setFocusable(false);
    	zonesButton.setToolTipText("Линии зон света и накопления минералов поверх карты");
    	zonesButton.addActionListener(e -> overlay.setZonesVisible(zonesButton.isSelected()));
    	JToolBar bar = (JToolBar) layout.getLayoutComponent(BorderLayout.NORTH);
    	bar.addSeparator();
    	bar.add(legendButton);
    	bar.add(zonesButton);
    	// координаты клетки под курсором - справа в панели инструментов: в строке состояния на узком экране не хватает места
    	bar.add(Box.createHorizontalGlue());
    	bar.add(hoverLabel);

    	legendPanel.setView(views[0]);
    	container.add(legendPanel, BorderLayout.EAST);
    }

    /** Открывает окно статистики (создается при первом вызове). Вызывать в EDT. */
    void showStatsWindow()
    {
    	if(statsWindow==null)
    		statsWindow = new StatsWindow(stats, this::getFileDirectory);
    	statsWindow.showWindow();
    }
    /** Создает мир по размеру панели, если его еще нет (на паузе). */
    void ensureWorld()
    {
    	if(world==null)
    	{
        	world = new World(window,panelWorldWidth(),panelWorldHeight());
        	world.setTargetGenerationsPerSecond(speedGps());
        	world.generateAdam();
        	world.requestPaint();
    	}
    }
    /** Ширина мира в клетках, помещающегося в панель (рамка вокруг мира занимает 2 пикселя, иначе крайний столбец обрезается) */
    int panelWorldWidth()
    {
    	return Math.max((paintPanel.getWidth()-2)/BOTW, 1);// Ширина доступной части экрана для рисования карты
    }
    /** Высота мира в клетках, помещающегося в панель */
    int panelWorldHeight()
    {
    	return Math.max((paintPanel.getHeight()-2)/BOTH, 1);// Боты 4 пикселя
    }
    // ======================= жизненный цикл мира: новый мир, загрузка снимка =======================
    /** Пункты «Новый мир» и «Загрузить снимок в мир» в начало меню. */
    void addWorldMenuItems(JMenu menu)
    {
    	JMenuItem newWorldItem = new JMenuItem("Новый мир");
    	newWorldItem.addActionListener(e -> newWorldAction());
    	menu.add(newWorldItem);
    	JMenuItem loadSnapshotItem = new JMenuItem("Загрузить снимок в мир");
    	loadSnapshotItem.addActionListener(e -> loadSnapshotAction());
    	menu.add(loadSnapshotItem);
    	menu.addSeparator();
    }
    /** Новый мир по размеру панели с одним Адамом; зерно спрашиваем (пусто - случайное). Мир остается на паузе. Вызывать в EDT. */
    void newWorldAction()
    {
    	String text = JOptionPane.showInputDialog(this, "Зерно генератора случайных чисел (пусто - случайное):", "Новый мир", JOptionPane.QUESTION_MESSAGE);
    	if(text==null) return;// отмена
    	long seed;
    	text = text.trim();
    	if(text.isEmpty())
    		seed = System.currentTimeMillis();
    	else
    	{
    		try
    		{
    			seed = Long.parseLong(text);
    		}catch(NumberFormatException ex)
    		{
    			showError("Зерно должно быть целым числом: " + text);
    			return;
    		}
    	}
    	if(!finishRecordingBeforeReplace()) return;
    	ensureWorld();
    	int width = panelWorldWidth(), height = panelWorldHeight();
    	world.pause();
    	world.enqueue(w -> w.resetWorld(width, height, seed));
    	refreshControls();
    }
    /** Загрузка снимка (*.frame.cb.zip) в живой мир; размер мира становится размером снимка, мир остается на паузе. Вызывать в EDT. */
    void loadSnapshotAction()
    {
    	String dirName = getFileDirectory();
    	JFileChooser chooser = new JFileChooser(new File(dirName==null||dirName.isEmpty() ? "." : dirName));
    	chooser.setDialogTitle("Загрузить снимок в мир");
    	chooser.setFileFilter(new FileNameExtensionFilter("Снимок мира (*" + SnapshotReader.SNAPSHOT_SUFFIX + ")", SnapshotReader.SNAPSHOT_SUFFIX.substring(1)));
    	if(chooser.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION) return;
    	File file = chooser.getSelectedFile();
    	if(!finishRecordingBeforeReplace()) return;
    	ensureWorld();
    	SnapshotReader.Snapshot snapshot;
    	try
    	{
    		// читаем до любых изменений: если файл плохой, идущий мир не страдает
    		snapshot = SnapshotReader.readSnapshot(file, world);
    	}catch(IOException ex)
    	{
    		showError("Не удалось загрузить снимок " + file.getName() + ": " + ex.getMessage());
    		return;
    	}
    	long seed = System.currentTimeMillis();// состояние генератора в снимок не входит
    	world.pause();
    	world.enqueue(w -> w.applySnapshot(snapshot, seed));
    	refreshControls();
    }
    /** Если идет запись, предлагает остановить и сохранить ее (размер мира сменится). false - пользователь отказался или запись не сохранилась. */
    boolean finishRecordingBeforeReplace()
    {
    	if(world==null || !world.isRecording()) return true;
    	int answer = JOptionPane.showConfirmDialog(this, "Идет запись. Остановить и сохранить ее перед заменой мира?", "Запись", JOptionPane.YES_NO_OPTION);
    	if(answer!=JOptionPane.YES_OPTION) return false;
    	world.stopRecording();
    	if(!world.awaitRecordingSaved(10_000))
    	{
    		showError("Запись не успела сохраниться, мир не заменен");
    		return false;
    	}
    	recordItem.setText("Начать запись");
    	return true;
    }
    /** Сообщение об ошибке в диалоге (и в stderr). Можно вызывать из любого потока. */
    @Override
    public void showError(String message)
    {
    	System.err.println(message);
    	SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, message, "Ошибка", JOptionPane.ERROR_MESSAGE));
    }
    /** Целевая скорость для выбранного множителя, поколений в секунду */
    double speedGps()
    {
    	return speedGps(speedIndex);
    }
    /** Целевая скорость для позиции лестницы {@link #SPEEDS}, поколений в секунду; для «Макс» - без ограничения. */
    static double speedGps(int index)
    {
    	return SPEEDS[index]==SPEED_MAX ? Double.POSITIVE_INFINITY : SPEEDS[index] * World.BASE_GPS;
    }
    /** Текст кнопки скорости */
    static String speedLabel(int index)
    {
    	return SPEEDS[index]==SPEED_MAX ? "Макс" : "×" + SPEEDS[index];
    }
    /** Подсказка кнопки скорости */
    static String speedTooltip(int index)
    {
    	String hint = " (клавиши [ и ])";
    	if(SPEEDS[index]==SPEED_MAX)
    		return "Без ограничения — как в оригинале" + hint;
    	String text = (int)speedGps(index) + " поколений/с";
    	if(index==DEFAULT_SPEED_INDEX)
    		text += " — как старая стандартная";
    	return text + hint;
    }
    /** Панель скорости: пауза, шаг, семь скоростей и фактическая скорость. */
    JToolBar createSpeedToolBar()
    {
    	JToolBar bar = new JToolBar();
    	bar.setFloatable(false);

    	// кнопки не берут фокус: иначе Space нажал бы сфокусированную кнопку, а не поставил паузу
    	pauseButton.setFocusable(false);
    	pauseButton.setToolTipText("Запустить / пауза (Пробел)");
    	pauseButton.setPreferredSize(new Dimension(110, 26));
    	pauseButton.addActionListener(e -> togglePauseAction());
    	bar.add(pauseButton);

    	stepButton.setFocusable(false);
    	stepButton.setToolTipText("Одно поколение (только на паузе)");
    	stepButton.addActionListener(e -> stepAction());
    	bar.add(stepButton);

    	bar.addSeparator();
    	bar.add(new JLabel(" Скорость: "));
    	ButtonGroup group = new ButtonGroup();
    	for(int i=0;i<SPEEDS.length;i++)
    	{
    		final int index = i;
    		JToggleButton button = new JToggleButton(speedLabel(i));
    		button.setFocusable(false);
    		button.setToolTipText(speedTooltip(i));
    		button.addActionListener(e -> setSpeed(index));
    		group.add(button);
    		bar.add(button);
    		speedButtons[i] = button;
    	}

    	bar.addSeparator();
    	actualGpsLabel.setPreferredSize(new Dimension(190, 18));
    	actualGpsLabel.setToolTipText("Фактическая скорость; на заполненном мире может быть ниже выбранной");
    	bar.add(actualGpsLabel);
    	return bar;
    }
    /** Горячие клавиши, работающие при любом фокусе внутри окна. */
    void installHotkeys()
    {
    	InputMap inputs = getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
    	ActionMap actions = getRootPane().getActionMap();
    	// скобки привязаны к кодам клавиш, а не к символам: так они работают и в русской раскладке
    	// Space реагирует один раз на нажатие: автоповтор при удержании (повторные нажатия без отпускания) игнорируем
    	bindKey(inputs, actions, KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0, false), "togglePause", () ->
    	{
    		if(spaceDown) return;
    		spaceDown = true;
    		togglePauseAction();
    	});
    	bindKey(inputs, actions, KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0, true), "spaceReleased", () -> spaceDown = false);
    	// потеряли фокус с зажатым Space - отпускание придет не нам, сбрасываем сами
    	addWindowFocusListener(new WindowAdapter()
    	{
    		@Override
    		public void windowLostFocus(WindowEvent e)
    		{
    			spaceDown = false;
    		}
    	});
    	bindKey(inputs, actions, KeyEvent.VK_CLOSE_BRACKET, "speedUp", () -> setSpeed(speedIndex + 1));
    	bindKey(inputs, actions, KeyEvent.VK_OPEN_BRACKET, "speedDown", () -> setSpeed(speedIndex - 1));
    }
    private static void bindKey(InputMap inputs, ActionMap actions, int keyCode, String name, Runnable action)
    {
    	bindKey(inputs, actions, KeyStroke.getKeyStroke(keyCode, 0), name, action);
    }
    private static void bindKey(InputMap inputs, ActionMap actions, KeyStroke stroke, String name, Runnable action)
    {
    	inputs.put(stroke, name);
    	actions.put(name, new AbstractAction()
    	{
    		public void actionPerformed(ActionEvent e)
    		{
    			action.run();
    		}
    	});
    }
    /** Запустить / поставить на паузу (кнопка, пункт меню и Space). Вызывать в EDT. */
    void togglePauseAction()
    {
    	ensureWorld();
    	world.togglePause();
    	refreshControls();
    }
    /** Одно поколение; только на паузе. Вызывать в EDT. */
    void stepAction()
    {
    	ensureWorld();
    	if(world.isPaused())
    		world.step(1);
    	refreshControls();
    }
    /** Выбрать скорость по индексу (за границами - ничего не делает). Вызывать в EDT. */
    void setSpeed(int index)
    {
    	if(index<0 || index>=SPEEDS.length) return;
    	speedIndex = index;
    	if(world!=null)
    		world.setTargetGenerationsPerSecond(speedGps());
    	refreshControls();
    }
    /** Приводит в соответствие с состоянием мира кнопки, пункт меню и метку скорости. Вызывать в EDT. */
    void refreshControls()
    {
    	boolean paused = world==null || world.isPaused();
    	String text = world==null ? "Запустить" : (paused ? "Продолжить" : "Пауза");
    	runItem.setText(text);
    	pauseButton.setText(text);
    	stepButton.setEnabled(paused);
    	speedButtons[speedIndex].setSelected(true);
    	double gps = paused ? 0 : world.getActualGenerationsPerSecond();
    	actualGpsLabel.setText(String.format(" Фактически: %.1f пок./с", gps));
    }
    /** Выход: корректно завершаем запись, если она велась */
    void exit()
    {
    	if(world!=null && world.isRecording())
    	{
    		world.stopRecording();
    		if(!world.awaitRecordingSaved(10_000))
    			System.err.println("Запись не успела сохраниться");
    	}
    	System.exit(0);
    }
    void showPropertyDialog()
    {
    	JTextField fileDirectoryName = new JTextField();
    	fileDirectoryName.setText(getFileDirectory());
    	final JComponent[] inputs = new JComponent[]
    			{
    	        	new JLabel("Директория для хранения файлов записи"),
    	        	fileDirectoryName,
    			};
    	int result = JOptionPane.showConfirmDialog(window, inputs, "Настройки",JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE,null);
    	if (result == JOptionPane.OK_OPTION)
    	{
    		window.setFileDirectory(fileDirectoryName.getText());
    	}
    }
    protected void setFileDirectory(String name)
	{
    	this.properties.setFileDirectory(name);
	}
    protected String getFileDirectory()
	{
    	return this.properties.getFileDirectory();
	}
	class CustomListener implements MouseListener {

        public void mouseClicked(MouseEvent e) {
        	if(world==null || !world.isPaused()) return;//Если идет обсчет не суетимся, выводить ничего не надо.

        	Point p	= e.getPoint();
        	int x	= (int) p.getX();
        	int y	= (int) p.getY();
        	// клетка (botX, botY) рисуется с пикселя (botX*BOTW, botY*BOTH), см. AbstractView
        	int botX=x/BOTW;
        	int botY=y/BOTH;
        	JComponent component = (JComponent)e.getSource();
        	// данные бота читаем в потоке мира, показываем в EDT
        	world.enqueueRead(w ->
        	{
        		if(botX>=w.width || botY>=w.height) return;// клик вне мира
        		Bot bot	= w.getBot(botX,botY);
        		if(bot==null) return;
        		String text = describeBot(bot);
        		SwingUtilities.invokeLater(() -> showBotTooltip(component, botX, botY, x, y, text));
        	});
        }

        public void mouseEntered(MouseEvent e) {}

        public void mouseExited(MouseEvent e) {}

        public void mousePressed(MouseEvent e) {}

        public void mouseReleased(MouseEvent e) {}
   }
	/** Описание бота для всплывающей подсказки (вызывать в потоке мира) */
	static String describeBot(Bot bot)
	{
		StringBuilder buf	= new StringBuilder();
		buf.append("<html>");
		buf.append("<p>Многоклеточный: ");
		switch(bot.isMulti())
		{
			case 0:// - нет,
				buf.append("нет</p>");
				break;
			case 1:// - есть MPREV,
				buf.append("есть MPREV</p>");
				break;
			case 2:// - есть MNEXT,
				buf.append("есть MNEXT</p>");
				break;
			case 3:// есть MPREV и MNEXT
				buf.append("есть MPREV и MNEXT</p>");
				break;
		}
		buf.append("<p>c_blue="+bot.c_blue);
		buf.append("<p>c_green="+bot.c_green);
		buf.append("<p>c_red="+bot.c_red);
		buf.append("<p>direction="+bot.direction);
		buf.append("<p>health="+bot.health);
		buf.append("<p>mineral="+bot.mineral);

		IBotGeneController cont;
        for (int i = 0; i < Bot.MIND_SIZE; i++)
        {//15
            int command = bot.mind[i];  // текущая команда

            // Получаем обработчика команды
            cont	= Bot.geneController[command];
            if(cont!=null)// если обработчик такой команды назначен
            {
            	buf.append("<p>");
            	buf.append(String.valueOf(i));
            	buf.append("&nbsp;");
            	buf.append(cont.getDescription(bot, i));
            	buf.append("</p>");
            }
        }

	    buf.append("</html>");
	    return buf.toString();
	}
	/** Подсвечивает клетку и показывает подсказку (вызывать в EDT) */
	void showBotTooltip(JComponent component, int botX, int botY, int x, int y, String text)
	{
		Image img = buffer;
		if(img!=null)
		{
			Graphics g	= img.getGraphics();
			g.setColor(Color.MAGENTA);
			g.fillRect(botX * BOTW, botY * BOTH, BOTW, BOTH);
			g.dispose();
			paintPanel.repaint();
		}
		paintPanel.setToolTipText(text);
        MouseEvent phantom = new MouseEvent(
                component,
                MouseEvent.MOUSE_MOVED,
                System.currentTimeMillis()-2000,
                0,
                x,
                y,
                0,
                false);

        ToolTipManager.sharedInstance().mouseMoved(phantom);
	}
	@Override
	public void setView(IView view)
	{
		this.view	= view;
		legendPanel.setView(view);
		if(world!=null)
			world.requestPaint();
	}
	/**
	 * Отрисовка мира. Вызывается потоком мира между поколениями:
	 * рисуем в буфер здесь же, а метки и repaint() - в EDT.
	 */
    public void paint() {
    	Image img = this.view.paint(world,this.paintPanel);
    	stats.onFrame(world, world.isPaused());// статистика раз за кадр, а не за поколение
    	// значения снимаем сейчас, пока мир не меняется
    	String generation = " Generation: " + world.generation;
    	String population = " Population: " + world.population;
    	String organic = " Organic: " + world.organic;
    	String recorderBuffer = " Buffer: " + world.recorder.getBufferSize();
    	String seedText = " Сид: " + world.getSeed();
        // сезоны (T10): текущий уровень солнца в процентах от обычного; при выключенных сезонах метка скрыта
        boolean seasons = world.getParams().seasons;
        String sunText = seasons ? " Солнце: " + Math.round(world.getParams().sunScale(world.generation) * 100) + "%" : "";
        Runtime runtime = Runtime.getRuntime();
        long memory = runtime.totalMemory() - runtime.freeMemory();
        String memoryText = " Memory MB: " + (memory/(1024L * 1024L));
        String frameSaved = " Saved frames: " + world.recorder.getFrameSavedCounter();
        String frameSkip = " Skip frames: " + world.recorder.getFrameSkipSize();
        boolean recording = world.isRecording();

        SwingUtilities.invokeLater(() ->
        {
        	buffer = img;
	        generationLabel.setText(generation);
	        populationLabel.setText(population);
	        organicLabel.setText(organic);
	        recorderBufferLabel.setText(recorderBuffer);
	        memoryLabel.setText(memoryText);
	        frameSavedCounterLabel.setText(frameSaved);
	        frameSkipSizeLabel.setText(frameSkip);
	        seedLabel.setText(seedText);
	        sunLabel.setVisible(seasons);
	        sunLabel.setText(sunText);
	        if(!recording)
	        	recordItem.setText("Начать запись");
	        refreshControls();
	        paintPanel.repaint();
        });
    }

    public static void main(String[] args) {
    	SwingUtilities.invokeLater(() -> MainWindow.window	= new MainWindow());
    }
    @Override
    public ProjectProperties getProperties()
    {
    	return this.properties;
    }
}
