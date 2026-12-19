package com.gielinorevents;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(GielinorEventsConfig.GROUP)
public interface GielinorEventsConfig extends Config
{
	String GROUP = "gielinorevents";

	@ConfigItem(
		keyName = "eventCode",
		name = "Event codes",
		description = "The code of your clan's event, for example MISK-7Q4F. More than one? Separate them with a comma. You can also type them in the side panel.",
		position = 1
	)
	default String eventCode()
	{
		return "";
	}

	@ConfigItem(
		keyName = "chatMode",
		name = "Chat messages",
		description = "Which drops that counted are shown in your chat box. The clan leader decides what is allowed.",
		position = 2
	)
	default ChatMode chatMode()
	{
		return ChatMode.EVERYONE;
	}

	@ConfigItem(
		keyName = "notify",
		name = "Notify when a drop counts",
		description = "A RuneLite notification when one of your drops ticks off a tile or goes to the staff for review.",
		position = 3
	)
	default boolean notifyDrops()
	{
		return true;
	}
}
