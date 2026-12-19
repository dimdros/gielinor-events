package com.gielinorevents;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the game messages the plugin cares about. Tags (colours) are already removed. */
final class ChatParse
{
	// "Your Vorkath kill count is: 51."  "Your completed Chambers of Xeric count is: 12."  "Your Barrows chest count is: 3."
	// "Your Corrupted Gauntlet completion count is: 4."  "Your subdued Wintertodt count is: 20."
	private static final Pattern KC = Pattern.compile(
		"^Your (?:completed |subdued )?(.+?) (?:kill |chest |completion |success |harvest )?count is: ?([\\d,]+)", Pattern.CASE_INSENSITIVE);
	private static final Pattern CLOG = Pattern.compile("^New item added to your collection log: (.+?)\\.?$", Pattern.CASE_INSENSITIVE);
	private static final String[] PET = {
		"You have a funny feeling like you're being followed",
		"You feel something weird sneaking into your backpack",
		"You have a funny feeling like you would have been followed",
	};

	private ChatParse()
	{
	}

	/** The boss or activity of a kill count message, or null. */
	static String killCount(String msg)
	{
		Matcher m = KC.matcher(msg == null ? "" : msg.trim());
		return m.find() ? m.group(1).trim() : null;
	}

	/** The item of a collection log message, or null. */
	static String collectionLog(String msg)
	{
		Matcher m = CLOG.matcher(msg == null ? "" : msg.trim());
		return m.find() ? m.group(1).trim() : null;
	}

	/** A pet message. It does not say which pet: that comes from the last kill. */
	static boolean pet(String msg)
	{
		if (msg == null)
		{
			return false;
		}
		for (String p : PET)
		{
			if (msg.contains(p))
			{
				return true;
			}
		}
		return false;
	}

	/** Names to try for a boss in a chat message: "Nightmare" is "The Nightmare" in the list, and the other way round. */
	static List<String> names(String n)
	{
		List<String> out = new ArrayList<>();
		out.add(n);
		if (n.regionMatches(true, 0, "The ", 0, 4))
		{
			out.add(n.substring(4));
		}
		else
		{
			out.add("The " + n);
		}
		return out;
	}
}
