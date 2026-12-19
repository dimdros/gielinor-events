package com.gielinorevents;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.AsyncBufferedImage;

/** The small parts of the side panel: a tile of the bingo board, a task of a sea battle, and a few icons. */
final class TileViews
{
	static final Color DONE_BG = new Color(0x1f, 0x3a, 0x22);
	static final Color DONE_FG = new Color(0x6e, 0xdc, 0x78);
	static final Color PENDING_BG = new Color(0x42, 0x34, 0x12);
	static final Color PENDING_FG = new Color(0xf0, 0xbe, 0x50);
	static final Color HIDDEN_BG = new Color(0x1c, 0x28, 0x33);
	static final Color HIDDEN_FG = new Color(0x78, 0xa0, 0xbe);
	static final Color CELL_BG = ColorScheme.DARKER_GRAY_COLOR;
	static final Color ACCENT = ColorScheme.BRAND_ORANGE;

	private TileViews()
	{
	}

	/** One square of the bingo board: the item picture, a tick when done, progress when half way. */
	static class TileCell extends JComponent
	{
		private final Watch.Tile tile;
		private final BufferedImage image;
		private final Supplier<String> selected;
		private boolean hover;

		TileCell(Watch.Tile tile, BufferedImage image, Supplier<String> selected, Consumer<Watch.Tile> onClick, String tip)
		{
			this.tile = tile;
			this.image = image;
			this.selected = selected;
			setOpaque(true);
			setToolTipText(tip);
			if (image instanceof AsyncBufferedImage)
			{
				((AsyncBufferedImage) image).onLoaded(this::repaint);
			}
			if (tile != null)
			{
				setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
				addMouseListener(new MouseAdapter()
				{
					@Override
					public void mouseEntered(MouseEvent e)
					{
						hover = true;
						repaint();
					}

					@Override
					public void mouseExited(MouseEvent e)
					{
						hover = false;
						repaint();
					}

					@Override
					public void mouseClicked(MouseEvent e)
					{
						onClick.accept(tile);
					}
				});
			}
		}

		@Override
		protected void paintComponent(Graphics g0)
		{
			Graphics2D g = (Graphics2D) g0.create();
			int w = getWidth(), h = getHeight();
			boolean hidden = tile != null && !tile.visible;
			Color bg = tile == null ? ColorScheme.DARK_GRAY_COLOR : hidden ? HIDDEN_BG : tile.done ? DONE_BG : tile.pending ? PENDING_BG : CELL_BG;
			if (hover && tile != null && !tile.done)
			{
				bg = bg.brighter();
			}
			g.setColor(bg);
			g.fillRect(0, 0, w, h);
			if (tile == null)
			{
				g.dispose();
				return;
			}
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
			if (hidden)
			{
				g.setFont(FontManager.getRunescapeBoldFont());
				g.setColor(HIDDEN_FG);
				center(g, "?", w, h);
			}
			else if (image != null && image.getWidth() > 1)
			{
				// item sprites are pixel art: scale them with nearest neighbour, at most 1.5 times
				double s = Math.min(1.5, Math.min((w - 6) / (double) image.getWidth(), (h - 6) / (double) image.getHeight()));
				int iw = (int) Math.round(image.getWidth() * s), ih = (int) Math.round(image.getHeight() * s);
				g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
				g.drawImage(image, (w - iw) / 2, (h - ih) / 2, iw, ih, null);
			}
			else
			{
				g.setFont(FontManager.getRunescapeSmallFont());
				g.setColor(ColorScheme.LIGHT_GRAY_COLOR);
				center(g, initials(tile.name), w, h);
			}
			if (tile.visible && tile.done)
			{
				badge(g, w, DONE_FG);
			}
			else if (tile.visible && tile.pending)
			{
				badge(g, w, PENDING_FG);
			}
			else if (tile.visible && tile.need != null && tile.need > 1 && tile.have > 0)
			{
				String p = tile.have + "/" + tile.need;
				g.setFont(FontManager.getRunescapeSmallFont());
				FontMetrics fm = g.getFontMetrics();
				if (fm.stringWidth(p) > w - 4)
				{
					// too wide for a small square: just how many so far
					p = String.valueOf(tile.have);
				}
				int x = w - fm.stringWidth(p) - 2, y = h - 2;
				g.setColor(Color.BLACK);
				g.drawString(p, x + 1, y + 1);
				g.setColor(PENDING_FG);
				g.drawString(p, x, y);
			}
			if (tile.visible && tile.id != null && tile.id.equals(selected.get()))
			{
				g.setColor(ACCENT);
				g.setStroke(new BasicStroke(2));
				g.drawRect(1, 1, w - 2, h - 2);
			}
			else if (hover)
			{
				g.setColor(ColorScheme.MEDIUM_GRAY_COLOR);
				g.drawRect(0, 0, w - 1, h - 1);
			}
			g.dispose();
		}

		/** A small round mark in the top right corner: green with a tick when done, yellow while waiting for review. */
		private static void badge(Graphics2D g, int w, Color c)
		{
			int d = Math.max(9, Math.min(13, w / 4));
			int x = w - d - 2, y = 2;
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setColor(new Color(0, 0, 0, 140));
			g.fillOval(x - 1, y - 1, d + 2, d + 2);
			g.setColor(c);
			g.fillOval(x, y, d, d);
			g.setColor(new Color(0x12, 0x12, 0x12));
			if (c == DONE_FG)
			{
				g.setStroke(new BasicStroke(Math.max(1.4f, d / 7f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.drawLine(x + d * 26 / 100, y + d * 52 / 100, x + d * 44 / 100, y + d * 70 / 100);
				g.drawLine(x + d * 44 / 100, y + d * 70 / 100, x + d * 76 / 100, y + d * 32 / 100);
			}
			else
			{
				int r = Math.max(2, d / 5);
				g.fillOval(x + (d - r) / 2, y + (d - r) / 2, r, r);
			}
		}
	}

	/** One task of a sea battle: picture, name, and a tick or progress. */
	static JPanel taskRow(Watch.Tile t, BufferedImage image, Supplier<String> selected, Consumer<Watch.Tile> onClick)
	{
		JPanel row = new JPanel(new BorderLayout(6, 0));
		Color bg = t.done ? DONE_BG : t.pending ? PENDING_BG : CELL_BG;
		row.setBackground(bg);
		boolean sel = t.id != null && t.id.equals(selected.get());
		row.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(sel ? ACCENT : bg, sel ? 2 : 2),
			new EmptyBorder(2, 4, 2, 6)));
		JLabel pic = new JLabel();
		pic.setPreferredSize(new Dimension(36, 32));
		pic.setHorizontalAlignment(JLabel.CENTER);
		if (image instanceof AsyncBufferedImage)
		{
			((AsyncBufferedImage) image).addTo(pic);
		}
		row.add(pic, BorderLayout.WEST);
		// the row is the panel minus its borders (14), the picture (36), the gaps (12) and the state (up to 42)
		JLabel name = new JLabel("<html><body style='width:" + (GielinorEventsPanel.INNER - 104) + "pt'>" + esc(t.name) + "</body></html>");
		name.setFont(FontManager.getRunescapeSmallFont());
		name.setForeground(t.done ? DONE_FG : Color.WHITE);
		row.add(name, BorderLayout.CENTER);
		JLabel state = new JLabel();
		state.setFont(FontManager.getRunescapeSmallFont());
		if (t.done)
		{
			state.setIcon(new CheckIcon(DONE_FG));
		}
		else if (t.pending)
		{
			state.setText("review");
			state.setForeground(PENDING_FG);
		}
		else if (t.need != null && t.need > 1)
		{
			state.setText(t.have + "/" + t.need);
			state.setForeground(t.have > 0 ? PENDING_FG : ColorScheme.LIGHT_GRAY_COLOR);
		}
		row.add(state, BorderLayout.EAST);
		row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		MouseAdapter click = new MouseAdapter()
		{
			@Override
			public void mouseEntered(MouseEvent e)
			{
				if (!t.done)
				{
					row.setBackground(bg.brighter());
				}
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				row.setBackground(bg);
			}

			@Override
			public void mouseClicked(MouseEvent e)
			{
				onClick.accept(t);
			}
		};
		row.addMouseListener(click);
		for (Component c : row.getComponents())
		{
			c.addMouseListener(click);
		}
		return row;
	}

	/** A thin progress bar. */
	static class Bar extends JComponent
	{
		private double part;

		Bar()
		{
			setPreferredSize(new Dimension(10, 6));
			setMinimumSize(new Dimension(10, 6));
		}

		void set(double part)
		{
			this.part = Math.max(0, Math.min(1, part));
			repaint();
		}

		@Override
		protected void paintComponent(Graphics g)
		{
			g.setColor(ColorScheme.DARK_GRAY_COLOR);
			g.fillRect(0, 0, getWidth(), getHeight());
			g.setColor(ACCENT);
			g.fillRect(0, 0, (int) Math.round(getWidth() * part), getHeight());
		}
	}

	/** A green tick, for done tasks and items. */
	static class CheckIcon implements Icon
	{
		private final Color color;

		CheckIcon(Color color)
		{
			this.color = color;
		}

		@Override
		public void paintIcon(Component c, Graphics g0, int x, int y)
		{
			Graphics2D g = (Graphics2D) g0.create();
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setColor(color);
			g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.drawLine(x + 2, y + 6, x + 5, y + 9);
			g.drawLine(x + 5, y + 9, x + 10, y + 3);
			g.dispose();
		}

		@Override
		public int getIconWidth()
		{
			return 12;
		}

		@Override
		public int getIconHeight()
		{
			return 12;
		}
	}

	/** A round dot in the team colour. */
	static class DotIcon implements Icon
	{
		private final Color color;

		DotIcon(Color color)
		{
			this.color = color;
		}

		@Override
		public void paintIcon(Component c, Graphics g0, int x, int y)
		{
			Graphics2D g = (Graphics2D) g0.create();
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setColor(color);
			g.fillOval(x, y + 1, 9, 9);
			g.dispose();
		}

		@Override
		public int getIconWidth()
		{
			return 10;
		}

		@Override
		public int getIconHeight()
		{
			return 11;
		}
	}

	static Color parseColor(String hex, Color fallback)
	{
		try
		{
			if (hex != null && hex.matches("#?[0-9a-fA-F]{6}"))
			{
				return new Color(Integer.parseInt(hex.replace("#", ""), 16));
			}
		}
		catch (NumberFormatException ignored)
		{
			// fall back
		}
		return fallback;
	}

	static String initials(String name)
	{
		if (name == null || name.trim().isEmpty())
		{
			return "?";
		}
		StringBuilder b = new StringBuilder();
		for (String w : name.trim().split("\\s+"))
		{
			if (b.length() < 2 && !w.isEmpty() && Character.isLetterOrDigit(w.charAt(0)))
			{
				b.append(Character.toUpperCase(w.charAt(0)));
			}
		}
		return b.length() == 0 ? "?" : b.toString();
	}

	static String esc(String s)
	{
		return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private static void center(Graphics2D g, String s, int w, int h)
	{
		FontMetrics fm = g.getFontMetrics();
		g.drawString(s, (w - fm.stringWidth(s)) / 2, (h - fm.getHeight()) / 2 + fm.getAscent());
	}

	static Font small()
	{
		return FontManager.getRunescapeSmallFont();
	}
}
