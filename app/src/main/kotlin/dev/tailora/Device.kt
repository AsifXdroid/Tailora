package dev.tailora

/** A saved computer. auto means connect to it directly when the app opens (at most one); group is its group name, null means no group. */
data class Device(val origin: String, val name: String, val auto: Boolean = false, val group: String? = null) {
    companion object {
        /** Without a name, use the first part of the address: the computer's name in Tailscale. */
        fun defaultName(origin: String) = origin.substringAfter("://").substringBefore(':').substringBefore('.')
    }
}

/** Adding the same computer twice keeps its original name and settings. */
fun List<Device>.adding(origin: String) = if (any { it.origin == origin }) this else this + Device(origin, Device.defaultName(origin))

fun List<Device>.without(origin: String) = filter { it.origin != origin }

fun List<Device>.renamed(origin: String, name: String) =
    map { if (it.origin == origin) it.copy(name = name.trim().take(40).ifEmpty { Device.defaultName(origin) }) else it }

/** Passing null clears every auto-connect choice. */
fun List<Device>.connectingTo(origin: String?) = map { it.copy(auto = it.origin == origin) }

/** The computer to connect to directly when the app opens; null shows the list first. Only an explicitly chosen auto-connect counts. */
fun List<Device>.startWith(): Device? = firstOrNull { it.auto }

fun List<Device>.movedTo(origin: String, group: String?) = map { if (it.origin == origin) it.copy(group = group) else it }

/** Group renaming; to == null means the group was deleted and its computers stay, ungrouped. */
fun List<Device>.groupRenamed(from: String, to: String?) = map { if (it.group == from) it.copy(group = to) else it }

/** One section of the home page. A null title shows no header; custom means a user-created group that can be renamed and deleted. */
data class Section(val key: String, val title: String?, val devices: List<Device>, val custom: Boolean = false)

/**
 * Without user groups, offline computers get their own section. With user groups, sections
 * follow the groups; offline computers stay inside theirs. Empty groups are shown too;
 * ungrouped computers come last.
 */
fun List<Device>.sections(groups: List<String>, isOffline: (Device) -> Boolean): List<Section> {
    if (groups.isEmpty()) {
        val (offline, ready) = partition(isOffline)
        return listOf(Section("ready", null, ready), Section("offline", "Offline", offline)).filter { it.devices.isNotEmpty() }
    }
    val rest = filter { it.group !in groups }
    return groups.map { name -> Section("group:$name", name, filter { it.group == name }, custom = true) } +
        listOf(Section("rest", "No group", rest)).filter { it.devices.isNotEmpty() }
}
