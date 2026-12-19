package com.gielinorevents;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Drops and kills that could not be sent (no internet, the server busy). They are kept in a file in the RuneLite
 * folder, so a restart loses nothing, and tried again: after 15 seconds, then less and less often (at most every
 * 5 minutes). Every message has its own id, so the server counts it once even if an answer got lost on the way.
 * After 6 hours a message is given up (the server would not believe its time anymore).
 */
class Outbox
{
	static final int MAX = 30;
	static final long MAX_AGE = 6 * 3600_000L;

	static class Item
	{
		String server;
		String code;
		JsonObject body;
		long first;
		int tries;
		long next;
	}

	private final File file;
	private final Gson gson;
	private final List<Item> items = new ArrayList<>();

	Outbox(File file, Gson gson)
	{
		this.file = file;
		this.gson = gson;
		load();
	}

	synchronized void add(Server server, String code, JsonObject body, long now)
	{
		Item it = new Item();
		it.server = server.name();
		it.code = code;
		it.body = body;
		it.first = now;
		it.tries = 0;
		it.next = now + 15_000;
		items.add(it);
		while (items.size() > MAX)
		{
			items.remove(0);
		}
		save();
	}

	/** The first message that may be tried now, or null. */
	synchronized Item due(long now)
	{
		for (Item it : items)
		{
			if (it.next <= now)
			{
				return it;
			}
		}
		return null;
	}

	/** Messages older than 6 hours: taken out and returned, so the player can be told. */
	synchronized List<Item> expired(long now)
	{
		List<Item> out = new ArrayList<>();
		for (Iterator<Item> i = items.iterator(); i.hasNext(); )
		{
			Item it = i.next();
			if (now - it.first > MAX_AGE)
			{
				out.add(it);
				i.remove();
			}
		}
		if (!out.isEmpty())
		{
			save();
		}
		return out;
	}

	synchronized void done(Item it)
	{
		items.remove(it);
		save();
	}

	synchronized void failed(Item it, long now)
	{
		it.tries++;
		it.next = now + Math.min(300_000L, 15_000L << Math.min(5, it.tries));
		save();
	}

	synchronized int size()
	{
		return items.size();
	}

	static Server serverOf(Item it)
	{
		try
		{
			return Server.valueOf(it.server);
		}
		catch (Exception e)
		{
			return Server.GIELINOR_EVENTS;
		}
	}

	private void load()
	{
		try
		{
			if (!file.exists())
			{
				return;
			}
			JsonArray arr = gson.fromJson(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8), JsonArray.class);
			if (arr == null)
			{
				return;
			}
			for (JsonElement e : arr)
			{
				Item it = gson.fromJson(e, Item.class);
				if (it != null && it.body != null)
				{
					items.add(it);
				}
			}
		}
		catch (Exception e)
		{
			// a broken file: start empty
			items.clear();
		}
	}

	private void save()
	{
		try
		{
			File dir = file.getParentFile();
			if (dir != null && !dir.exists() && !dir.mkdirs())
			{
				return;
			}
			File tmp = new File(file.getPath() + ".tmp");
			Files.write(tmp.toPath(), gson.toJson(items).getBytes(StandardCharsets.UTF_8));
			Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		}
		catch (IOException | UnsupportedOperationException e)
		{
			// not written: the messages stay in memory until RuneLite closes
		}
	}
}
