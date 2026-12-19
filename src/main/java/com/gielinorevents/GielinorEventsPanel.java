package com.gielinorevents;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/**
 * The side panel: the event code, your event and team, and the board.
 * A bingo is drawn as a grid of item pictures; a sea battle as a list of tasks.
 * Click a tile or task to see what counts for it.
 */
class GielinorEventsPanel extends PluginPanel
{
	/** What the panel shows for one event code. */
	static final class View
	{
		final String code;
		final String label;
		final String status;
		final Watch watch;

		View(String code, String label, String status, Watch watch)
		{
			this.code = code;
			this.label = label;
			this.status = status;
			this.watch = watch;
		}
	}

	/** Room for the content: the side panel minus its border. */
	static final int INNER = PluginPanel.PANEL_WIDTH - 20;
	private static final int TEXT = INNER - 24;
	private static final Color TEAL = new Color(0x2f, 0x9e, 0x8f);
	private static final String[] DIFFS = {"easy", "medium", "hard", "elite"};

	private final GielinorEventsPlugin plugin;
	private final ItemManager itemManager;
	private final Map<Integer, BufferedImage> images = new HashMap<>();
	private final JTextField codeField = new JTextField();
	private final JLabel statusLabel = new JLabel();
	private final JComboBox<String> picker = new JComboBox<>();
	private final JLabel queueLabel = new JLabel();
	private List<View> views = new ArrayList<>();
	private boolean filling;
	private final JPanel eventCard = new JPanel(new GridBagLayout());
	private final JLabel eventName = new JLabel();
	private final JLabel teamLabel = new JLabel();
	private final JLabel scoreLabel = new JLabel();
	private final JLabel timeLabel = new JLabel();
	private final TileViews.Bar bar = new TileViews.Bar();
	private final JPanel boardHolder = new JPanel(new BorderLayout());
	private final JPanel detail = new JPanel(new GridBagLayout());
	private final JTextArea logArea = new JTextArea(5, 1);
	private final Deque<String> log = new ArrayDeque<>();
	private final Timer timer = new Timer(30_000, e -> showTime());
	private Watch watch;
	private String selectedId;

	GielinorEventsPanel(GielinorEventsPlugin plugin, ItemManager itemManager)
	{
		this.plugin = plugin;
		this.itemManager = itemManager;
		setBorder(new EmptyBorder(10, 10, 10, 10));
		setLayout(new GridBagLayout());
		Stack s = new Stack(this);

		JLabel title = new JLabel("Gielinor Events");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		s.add(title, 6);

		JPanel codeRow = new JPanel(new BorderLayout(6, 0));
		// columns, not the text, decide the width: several codes must not make the panel wider
		codeField.setColumns(8);
		codeField.setToolTipText("The code your clan leader gave you, for example MISK-7Q4F. More than one? Separate them with a comma.");
		JButton connect = new JButton("Connect");
		connect.addActionListener(e -> {
			plugin.setCodes(codeField.getText());
			plugin.connectAll();
		});
		codeField.addActionListener(e -> connect.doClick());
		codeRow.add(codeField, BorderLayout.CENTER);
		codeRow.add(connect, BorderLayout.EAST);
		s.add(codeRow, 4);

		// more than one code: pick which event to show
		picker.setToolTipText("Which of your codes to show");
		picker.setPreferredSize(new Dimension(INNER, 26));
		picker.setMaximumSize(new Dimension(INNER, 26));
		picker.addActionListener(e -> {
			int i = picker.getSelectedIndex();
			if (!filling && i >= 0 && i < views.size())
			{
				plugin.select(views.get(i).code);
			}
		});
		s.add(picker, 6);

		statusLabel.setFont(FontManager.getRunescapeSmallFont());
		statusLabel.setForeground(TEAL);
		s.add(statusLabel, 4);
		queueLabel.setFont(FontManager.getRunescapeSmallFont());
		queueLabel.setForeground(TileViews.PENDING_FG);
		s.add(queueLabel, 10);

		eventCard.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		eventCard.setBorder(new EmptyBorder(8, 8, 8, 8));
		Stack c = new Stack(eventCard);
		eventName.setFont(FontManager.getRunescapeBoldFont());
		eventName.setForeground(Color.WHITE);
		c.add(eventName, 2);
		teamLabel.setFont(FontManager.getRunescapeSmallFont());
		teamLabel.setForeground(Color.WHITE);
		c.add(teamLabel, 4);
		scoreLabel.setFont(FontManager.getRunescapeSmallFont());
		scoreLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		c.add(scoreLabel, 2);
		timeLabel.setFont(FontManager.getRunescapeSmallFont());
		timeLabel.setForeground(TileViews.ACCENT);
		c.add(timeLabel, 6);
		c.add(bar, 0);
		s.add(eventCard, 8);

		boardHolder.setOpaque(false);
		s.add(boardHolder, 8);

		detail.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		detail.setBorder(new EmptyBorder(8, 8, 8, 8));
		s.add(detail, 12);

		JLabel logTitle = new JLabel("Log");
		logTitle.setFont(FontManager.getRunescapeSmallFont());
		logTitle.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		s.add(logTitle, 2);
		logArea.setEditable(false);
		logArea.setLineWrap(true);
		logArea.setWrapStyleWord(true);
		logArea.setFont(FontManager.getRunescapeSmallFont());
		logArea.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		logArea.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		logArea.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
		s.add(logArea, 6);
		JLabel note = new JLabel(wrap("Only drops and kills on your team's board are sent, with a screenshot. Everything else stays on your computer.", TEXT));
		note.setFont(FontManager.getRunescapeSmallFont());
		note.setForeground(Color.GRAY);
		s.add(note, 0);
		s.end();

		// the time left counts down while the panel is open
		timer.start();
		update("", new ArrayList<>(), null, "Type the event code from your clan leader and click Connect.", 0);
	}

	/** All codes, which one is shown, the status when there is none, and how many messages wait in the queue. */
	void update(String codes, List<View> list, String selected, String none, int queued)
	{
		if (!codeField.hasFocus())
		{
			codeField.setText(codes);
		}
		views = list;
		View v = null;
		filling = true;
		picker.removeAllItems();
		for (View x : list)
		{
			picker.addItem(x.label);
			if (x.code.equals(selected))
			{
				v = x;
			}
		}
		if (v == null && !list.isEmpty())
		{
			v = list.get(0);
		}
		if (v != null)
		{
			picker.setSelectedIndex(list.indexOf(v));
		}
		filling = false;
		picker.setVisible(list.size() > 1);
		queueLabel.setText(queued == 0 ? "" : wrap(queued + (queued == 1 ? " message waits" : " messages wait") + " to be sent: no connection. They go as soon as there is one.", TEXT));
		queueLabel.setVisible(queued > 0);
		show(v == null ? none : v.status, v == null ? null : v.watch);
	}

	private void show(String status, Watch w)
	{
		statusLabel.setText(wrap(status, TEXT));
		watch = w;
		boolean board = w != null && (w.isBingo() || w.isSeaBattle());
		eventCard.setVisible(w != null && w.eventName != null && w.teamName != null);
		if (eventCard.isVisible())
		{
			eventName.setText(wrap(w.eventName, TEXT));
			teamLabel.setText(w.teamName);
			teamLabel.setIcon(new TileViews.DotIcon(TileViews.parseColor(w.teamColor, Color.LIGHT_GRAY)));
			scoreLabel.setText(wrapHtml(scoreText(w), TEXT));
			bar.setVisible(w.score != null && w.score.total > 0);
			if (w.score != null && w.score.total > 0)
			{
				bar.set(w.score.tiles / (double) w.score.total);
			}
			showTime();
		}
		if (selectedId != null && (w == null || w.tile(selectedId) == null))
		{
			selectedId = null;
		}
		boardHolder.removeAll();
		if (board)
		{
			boardHolder.add(w.isBingo() ? grid(w) : tasks(w), BorderLayout.CENTER);
		}
		boardHolder.setVisible(board);
		// a sea battle shows the explanation under the task itself, because its list can be long
		detail.setVisible(board && !w.isSeaBattle());
		showDetail();
		revalidate();
		repaint();
	}

	void stop()
	{
		timer.stop();
	}

	void log(String text)
	{
		SwingUtilities.invokeLater(() -> {
			log.addFirst(new SimpleDateFormat("HH:mm").format(new Date()) + "  " + text);
			while (log.size() > 12)
			{
				log.removeLast();
			}
			logArea.setText(String.join("\n", log));
		});
	}

	/* ---------- the board ---------- */

	/** A bingo: size × size squares, in board order. Hidden iceberg tiles show a question mark. */
	private JComponent grid(Watch w)
	{
		int n = w.size, gap = n > 5 ? 2 : 3;
		JPanel g = new JPanel(new GridLayout(n, n, gap, gap));
		g.setBackground(ColorScheme.DARK_GRAY_COLOR);
		g.setPreferredSize(new Dimension(INNER, INNER));
		g.setMinimumSize(new Dimension(INNER, INNER));
		Map<Integer, Watch.Tile> byPos = new HashMap<>();
		for (Watch.Tile t : w.tiles())
		{
			byPos.put(t.pos, t);
		}
		for (int pos = 0; pos < n * n; pos++)
		{
			Watch.Tile t = byPos.get(pos);
			String tip = t == null ? null : !t.visible ? (t.label == null ? "" : t.label + ": ") + "hidden until a tile next to it is done"
				: (t.label == null || t.label.isEmpty() ? "" : t.label + ": ") + t.name;
			g.add(new TileViews.TileCell(t, t != null && t.visible ? image(t.icon) : null, () -> selectedId, this::select, tip));
		}
		return g;
	}

	/** A sea battle: the tasks, grouped by how hard they are. */
	private JComponent tasks(Watch w)
	{
		JPanel p = new JPanel(new GridBagLayout());
		p.setOpaque(false);
		Stack s = new Stack(p);
		s.add(text("Click a task to see what counts.", ColorScheme.LIGHT_GRAY_COLOR), 6);
		for (String d : DIFFS)
		{
			List<Watch.Tile> list = new ArrayList<>();
			for (Watch.Tile t : w.tiles())
			{
				if (t.visible && d.equals(t.diff))
				{
					list.add(t);
				}
			}
			if (list.isEmpty())
			{
				continue;
			}
			Integer per = w.shots == null ? null : w.shots.per.get(d);
			JLabel head = new JLabel(cap(d) + (per == null ? "" : "  -  " + per + (per == 1 ? " shot" : " shots") + " each"));
			head.setFont(FontManager.getRunescapeSmallFont());
			head.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			s.add(head, 3);
			for (Watch.Tile t : list)
			{
				s.add(TileViews.taskRow(t, image(t.icon), () -> selectedId, this::select), 3);
				if (t.id != null && t.id.equals(selectedId))
				{
					JPanel inline = new JPanel(new GridBagLayout());
					inline.setBackground(ColorScheme.DARKER_GRAY_COLOR);
					inline.setBorder(BorderFactory.createCompoundBorder(
						BorderFactory.createMatteBorder(0, 2, 0, 0, TileViews.ACCENT), new EmptyBorder(6, 8, 8, 8)));
					fillDetail(inline, t, false);
					s.add(inline, 6);
				}
			}
			s.gap(6);
		}
		s.end();
		return p;
	}

	private void select(Watch.Tile t)
	{
		if (!t.visible)
		{
			selectedId = null;
			showDetail(t);
			return;
		}
		selectedId = t.id.equals(selectedId) ? null : t.id;
		boardHolder.repaint();
		if (watch != null && watch.isSeaBattle())
		{
			// task rows draw their border when they are made
			boardHolder.removeAll();
			boardHolder.add(tasks(watch), BorderLayout.CENTER);
			boardHolder.revalidate();
		}
		showDetail();
	}

	/* ---------- what a tile asks ---------- */

	private void showDetail()
	{
		showDetail(watch == null || selectedId == null ? null : watch.tile(selectedId));
	}

	private void showDetail(Watch.Tile t)
	{
		fillDetail(detail, t, true);
	}

	/** What a tile or task asks, how far the team is, and who got it. */
	private void fillDetail(JPanel target, Watch.Tile t, boolean withTitle)
	{
		target.removeAll();
		Stack s = new Stack(target);
		if (t == null)
		{
			s.add(text("Click a tile to see what counts.", ColorScheme.LIGHT_GRAY_COLOR), 0);
		}
		else if (!t.visible)
		{
			s.add(bold((t.label == null ? "" : t.label + "  ") + "Hidden tile"), 4);
			s.add(text("This tile shows up when your team finishes a tile next to it.", ColorScheme.LIGHT_GRAY_COLOR), 0);
		}
		else
		{
			if (withTitle)
			{
				s.add(bold((t.label == null || t.label.isEmpty() ? "" : t.label + "  ") + t.name), 4);
			}
			JLabel state = text(stateText(t), t.done ? TileViews.DONE_FG : t.pending || t.have > 0 ? TileViews.PENDING_FG : ColorScheme.LIGHT_GRAY_COLOR, TEXT - 16);
			if (t.done)
			{
				state.setIcon(new TileViews.CheckIcon(TileViews.DONE_FG));
			}
			s.add(state, 2);
			s.add(text(pointsText(t), ColorScheme.LIGHT_GRAY_COLOR), 6);
			if (t.desc != null && !t.desc.trim().isEmpty())
			{
				s.add(text(t.desc, Color.WHITE), 6);
			}
			JLabel what = text("What counts", ColorScheme.LIGHT_GRAY_COLOR);
			s.add(what, 2);
			if ("kc".equals(t.kind))
			{
				s.add(text("Kill " + joinSources(t, " or ") + (t.count == null ? "" : " " + t.count + (t.count == 1 ? " time" : " times")) + ".", Color.WHITE), 4);
				if (t.icon > 0)
				{
					s.add(itemRow(t.icon, null, false), 2);
				}
			}
			else
			{
				s.add(text(ruleText(t), Color.WHITE), 4);
				int shown = 0;
				for (int id : t.items)
				{
					if (shown++ == 10)
					{
						s.add(text("and " + (t.items.size() - 10) + " more", ColorScheme.LIGHT_GRAY_COLOR), 2);
						break;
					}
					s.add(itemRow(id, watch.itemName(id), t.got.contains(id)), 2);
				}
				if (!t.sources.isEmpty())
				{
					s.gap(4);
					s.add(text("Only from " + joinSources(t, ", ") + ".", Color.WHITE), 2);
				}
			}
			if (!t.by.isEmpty())
			{
				s.gap(4);
				s.add(text((t.done ? "Done by " : "So far: ") + String.join(", ", t.by), ColorScheme.LIGHT_GRAY_COLOR), 0);
			}
		}
		s.end();
		target.revalidate();
		target.repaint();
	}

	private JPanel itemRow(int id, String name, boolean got)
	{
		JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setOpaque(false);
		JLabel pic = new JLabel();
		pic.setPreferredSize(new Dimension(36, 32));
		pic.setHorizontalAlignment(JLabel.CENTER);
		BufferedImage img = image(id);
		if (img instanceof net.runelite.client.util.AsyncBufferedImage)
		{
			((net.runelite.client.util.AsyncBufferedImage) img).addTo(pic);
		}
		row.add(pic, BorderLayout.WEST);
		if (name != null)
		{
			// room next to the picture (36 + 6) and the tick (16)
			JLabel l = text(name, got ? TileViews.DONE_FG : Color.WHITE, TEXT - 58);
			if (got)
			{
				l.setIcon(new TileViews.CheckIcon(TileViews.DONE_FG));
				l.setHorizontalTextPosition(JLabel.LEFT);
			}
			row.add(l, BorderLayout.CENTER);
		}
		return row;
	}

	/* ---------- texts ---------- */

	private static String scoreText(Watch w)
	{
		if (w.score == null)
		{
			return "";
		}
		Watch.Score sc = w.score;
		String rank = sc.teams > 1 ? ordinal(sc.rank) + " of " + sc.teams + " teams" : "";
		if ("zeeslag".equals(w.eventKind))
		{
			String shots = w.shots == null ? "" : "<br>Cannon shots: " + w.shots.left + " ready (" + w.shots.earned + " earned)";
			return "Ships sunk: " + sc.points + (rank.isEmpty() ? "" : ", " + rank) + shots;
		}
		return sc.tiles + " of " + sc.total + " tiles, " + sc.points + (sc.points == 1 ? " point" : " points") + (rank.isEmpty() ? "" : "<br>" + rank);
	}

	private void showTime()
	{
		Watch w = watch;
		if (w == null || w.eventEnd == 0)
		{
			timeLabel.setText("");
			return;
		}
		long now = plugin.now();
		if (now < w.eventStart)
		{
			timeLabel.setText("Starts in " + span(w.eventStart - now));
		}
		else if (now < w.eventEnd)
		{
			timeLabel.setText("Ends in " + span(w.eventEnd - now));
		}
		else
		{
			timeLabel.setText("This event is over");
		}
	}

	static String span(long ms)
	{
		long m = Math.max(1, ms / 60_000), h = m / 60, d = h / 24;
		if (d > 0)
		{
			return d + "d " + (h % 24) + "h";
		}
		if (h > 0)
		{
			return h + "h " + (m % 60) + "m";
		}
		return m + "m";
	}

	private static String stateText(Watch.Tile t)
	{
		boolean kc = "kc".equals(t.kind);
		if (t.done)
		{
			return t.doneAt > 0 ? "Done on " + new SimpleDateFormat("d MMM, HH:mm", Locale.ENGLISH).format(new Date(t.doneAt)) : "Done";
		}
		if (t.pending)
		{
			return "Waiting for review";
		}
		if (t.need != null && t.need > 1)
		{
			return t.have + " of " + t.need + (kc ? " kills" : "") + " so far";
		}
		return "Not done yet";
	}

	private String pointsText(Watch.Tile t)
	{
		if (t.diff != null && watch != null && watch.shots != null)
		{
			Integer per = watch.shots.per.get(t.diff);
			return cap(t.diff) + (per == null ? "" : ", " + per + (per == 1 ? " cannon shot" : " cannon shots"));
		}
		return t.points + (t.points == 1 ? " point" : " points");
	}

	private static String ruleText(Watch.Tile t)
	{
		int n = t.items.size();
		if ("set".equals(t.mode))
		{
			return n == 1 ? "This item:" : "One of each of these " + n + " items:";
		}
		int need = t.need == null ? 1 : t.need;
		if (need > 1)
		{
			return need + " in total" + (n == 1 ? ":" : ", of any of these:");
		}
		return n == 1 ? "This item:" : "Any one of these:";
	}

	private String joinSources(Watch.Tile t, String sep)
	{
		List<String> names = new ArrayList<>();
		for (String id : t.sources)
		{
			names.add(watch.sourceName(id));
		}
		return names.isEmpty() ? "the boss" : String.join(sep, names);
	}

	private static String ordinal(int n)
	{
		int m = n % 100;
		String suf = m >= 11 && m <= 13 ? "th" : n % 10 == 1 ? "st" : n % 10 == 2 ? "nd" : n % 10 == 3 ? "rd" : "th";
		return n + suf;
	}

	private static String cap(String s)
	{
		return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	/** Text from the server or the clan leader: always escaped, so it cannot add tags (or load pictures). */
	private static String wrap(String s, int width)
	{
		return wrapHtml(TileViews.esc(s), width);
	}

	/** Only for markup made here (line breaks between numbers). */
	private static String wrapHtml(String html, int width)
	{
		// Swing's HTML takes "pt" as one screen pixel (its "px" is about 1.3 pixels wide)
		return "<html><body style='width:" + width + "pt'>" + (html == null ? "" : html) + "</body></html>";
	}

	private static JLabel text(String s, Color c)
	{
		return text(s, c, TEXT);
	}

	private static JLabel text(String s, Color c, int width)
	{
		JLabel l = new JLabel(wrap(s, width));
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(c);
		return l;
	}

	private static JLabel bold(String s)
	{
		JLabel l = new JLabel(wrap(s, TEXT));
		l.setFont(FontManager.getRunescapeBoldFont());
		l.setForeground(Color.WHITE);
		return l;
	}

	private BufferedImage image(int id)
	{
		if (id <= 0 || itemManager == null)
		{
			return null;
		}
		return images.computeIfAbsent(id, itemManager::getImage);
	}

	/** Puts components under each other, full width, with a gap below each. */
	private static final class Stack
	{
		private final JPanel panel;
		private int y;
		private int gapBelow;

		Stack(JPanel panel)
		{
			this.panel = panel;
		}

		void add(JComponent c, int gap)
		{
			GridBagConstraints g = new GridBagConstraints();
			g.gridx = 0;
			g.gridy = y++;
			g.weightx = 1;
			g.fill = GridBagConstraints.HORIZONTAL;
			g.anchor = GridBagConstraints.NORTHWEST;
			g.insets = new Insets(gapBelow, 0, 0, 0);
			panel.add(c, g);
			gapBelow = gap;
		}

		void gap(int extra)
		{
			gapBelow += extra;
		}

		/** Pushes everything to the top. */
		void end()
		{
			GridBagConstraints g = new GridBagConstraints();
			g.gridx = 0;
			g.gridy = y++;
			g.weighty = 1;
			JPanel filler = new JPanel();
			filler.setOpaque(false);
			panel.add(filler, g);
		}
	}

	/** The side bar icon: a small board with a ticked tile, drawn in code. */
	static BufferedImage icon()
	{
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(new Color(0xe9, 0xdc, 0xbc));
		for (int x = 0; x < 3; x++)
		{
			for (int y = 0; y < 3; y++)
			{
				if (x == 2 && y == 2)
				{
					continue;
				}
				g.fillRoundRect(1 + x * 5, 1 + y * 5, 4, 4, 1, 1);
			}
		}
		g.setColor(new Color(0xff, 0xcf, 0x5a));
		g.fillRoundRect(9, 9, 6, 6, 2, 2);
		g.setColor(new Color(0x2b, 0x23, 0x1c));
		g.setStroke(new BasicStroke(1.2f));
		g.drawLine(10, 12, 12, 14);
		g.drawLine(12, 14, 14, 10);
		g.dispose();
		return img;
	}
}
