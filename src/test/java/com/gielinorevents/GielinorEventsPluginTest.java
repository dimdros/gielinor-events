package com.gielinorevents;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

// Run this (or the Gradle task "run") to start RuneLite with Gielinor Events for testing.
public class GielinorEventsPluginTest
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(GielinorEventsPlugin.class);
		RuneLite.main(args);
	}
}
