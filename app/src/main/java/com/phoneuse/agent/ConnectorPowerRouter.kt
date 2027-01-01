package com.phoneuse.agent

/**
 * HOPE v21 14-Connector Power Matrix.
 * Unifies all 14 built-in phone + Google + MCP connectors so HOPE routes and invokes
 * 100% of connected capabilities from HUD, Chat, and Live Mode.
 */
object ConnectorPowerRouter {

    data class ConnectorSlot(
        val id: String,
        val name: String,
        val category: String,
        val quickPrompt: String,
    )

    val ALL_14_CONNECTORS: List<ConnectorSlot> = listOf(
        ConnectorSlot("gmail", "Gmail", "GOOGLE", "Search my latest unread Gmail messages and summarize"),
        ConnectorSlot("drive", "Google Drive", "GOOGLE", "Search my Google Drive for recent study notes"),
        ConnectorSlot("calendar", "Calendar", "PHONE", "Check my calendar for today and give me a short plan"),
        ConnectorSlot("contacts", "Contacts", "PHONE", "Find contact details on my device"),
        ConnectorSlot("photos", "Photos", "PHONE", "Find my most recent photos on this tablet"),
        ConnectorSlot("sms", "SMS", "PHONE", "Check my recent important SMS messages"),
        ConnectorSlot("call_log", "Call Log", "PHONE", "Summarize my missed or recent calls"),
        ConnectorSlot("notifications", "Notifications", "PHONE", "Read and summarize my current notifications"),
        ConnectorSlot("location", "Location", "PHONE", "Check my current location and local info"),
        ConnectorSlot("alarms", "Alarms", "PHONE", "Check my next scheduled alarm"),
        ConnectorSlot("controls", "Device Controls", "SYSTEM", "Show Xiaomi Pad 6 diagnostics and quick controls"),
        ConnectorSlot("notion", "Notion MCP", "MCP", "Search my Notion workspace pages"),
        ConnectorSlot("outlook", "Outlook MCP", "MCP", "Check my Outlook mail and calendar"),
        ConnectorSlot("custom_mcp", "Custom MCP", "MCP", "List all connected custom MCP server tools"),
    )

    fun promptDirective(): String =
        "ALL 14 CONNECTORS ACTIVE (Gmail, Drive, Calendar, Contacts, Photos, SMS, Call Log, Notifications, Location, Alarms, Device Controls, Notion MCP, Outlook MCP, Custom MCP). Always invoke native connector tools directly before falling back to UI taps."
}
