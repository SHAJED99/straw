package io.github.shajed99.straw.browser

import java.util.regex.Pattern

/**
 * The hosts of adverts and trackers in `assets/blocklist.txt`, made by `tool/make_blocklist.py` from
 * EasyList and EasyPrivacy. About 100,000 names, kept as sorted hashes: under a megabyte of memory.
 */
internal class BlockList(lines: Sequence<String>) {
    /** An exception. [path] is null for the whole host; no [sites] means every site. */
    private class Allowed(val path: Pattern?, val sites: Set<String>)

    private val allowed = HashMap<String, MutableList<Allowed>>()
    private val hosts: LongArray
    /** Hosts that must not open as a page of their own unless the user goes there. */
    private val adPages: LongArray

    init {
        val block = LongList()
        val popup = LongList()
        var part = ""
        for (line in lines) when {
            line.isEmpty() || line[0] == '!' -> Unit
            line[0] == '[' -> part = line
            part == "[allow]" -> {
                val (host, path, sites) = line.split('\t')
                allowed.getOrPut(host) { mutableListOf() } += Allowed(path.takeIf { it.isNotEmpty() && it != "^" }?.let(::pattern),
                    sites.split(',').filter { it.isNotEmpty() }.toSet())
            }
            part == "[popup]" -> popup += hash(line)
            part == "[block]" -> block += hash(line)
        }
        hosts = block.sorted()
        adPages = popup.sorted()
    }

    /** Whether a page of one of the sites [from] may not load [url] from [host]. */
    fun blocks(host: String, url: String, from: Collection<String>) = refuses(hosts, "", host, url, from)

    /** Whether a page of one of the sites [from] may not send the user to [url]. */
    fun blocksPage(host: String, url: String, from: Collection<String>) = refuses(adPages, "popup:", host, url, from)

    private fun refuses(list: LongArray, kind: String, host: String, url: String, from: Collection<String>): Boolean {
        val names = withParents(host)
        val rule = names.firstOrNull { list.binarySearch(hash(it)) >= 0 } ?: return false
        // Not known who asks, or the site itself does.
        if (from.isEmpty()) return false
        val sites = from.flatMapTo(HashSet()) { withParents(it) }
        if (rule in sites) return false
        val rest = url.substringAfter("://").let { it.substring(it.indexOfFirst { c -> c in "/?#" }.takeIf { i -> i >= 0 } ?: it.length) }
        return names.none { name ->
            allowed[kind + name].orEmpty().any { (it.sites.isEmpty() || it.sites.any(sites::contains)) && it.path?.matcher(rest)?.lookingAt() != false }
        }
    }

    private companion object {
        /** a.b.example.com, b.example.com, example.com */
        fun withParents(host: String) = generateSequence(host) { it.substringAfter('.', "") }.takeWhile { '.' in it }.toList()

        /** The list's own signs: * for anything, ^ for the end of a word in an address, | for the end of the address. */
        fun pattern(rule: String): Pattern = Pattern.compile(Regex("[*^|]|[^*^|]+").findAll(rule).joinToString("") {
            when (it.value) {
                "*" -> ".*"
                "|" -> "$"
                "^" -> "(?:[^\\w.%-]|$)"
                else -> Pattern.quote(it.value)
            }
        }, Pattern.CASE_INSENSITIVE)

        /** FNV-1a, 64 bits. With this many names two would meet about once in a billion lists. */
        fun hash(name: String): Long {
            var h = -0x340d631b7bdddcdbL
            for (c in name) h = (h xor c.code.toLong()) * 0x100000001b3L
            return h
        }
    }

    private class LongList {
        private var items = LongArray(1024)
        private var size = 0
        operator fun plusAssign(value: Long) {
            if (size == items.size) items = items.copyOf(size * 2)
            items[size++] = value
        }
        fun sorted() = items.copyOf(size).apply { sort() }
    }
}
