package fr.flal.navipk.search

/** Pure selection rules for Smart Downloads, kept free of Android types so they can be tested. */
object SmartDownloadPlanner {
    private const val DAY_MS = 86_400_000L

    data class Rules(
        val maxBytes: Long,
        val maxSongs: Int,
        val includeRecent: Boolean,
        val includeFrequent: Boolean,
        val minPlays: Int,
        val autoCleanup: Boolean
    )

    data class Candidate(val songId: String, val plays: Int, val lastPlayedAt: Long, val sizeBytes: Long)

    /** A file already on disk that was added by Smart Downloads. Manual downloads are never passed in. */
    data class Existing(val songId: String, val sizeBytes: Long)

    data class Plan(val download: List<String>, val remove: List<String>)

    fun plan(
        candidates: List<Candidate>,
        existingSmart: List<Existing>,
        manualIds: Set<String>,
        protectedIds: Set<String>,
        rules: Rules,
        now: Long
    ): Plan {
        fun recent(c: Candidate) = rules.includeRecent && c.plays >= 2 && now - c.lastPlayedAt <= 7 * DAY_MS
        fun frequent(c: Candidate) = rules.includeFrequent && c.plays >= rules.minPlays
        // Play count, fading over about a month without a listen.
        fun score(c: Candidate) = c.plays / (1.0 + (now - c.lastPlayedAt).coerceAtLeast(0L) / (30.0 * DAY_MS))

        val wanted = candidates.filter { it.songId !in manualIds && (recent(it) || frequent(it)) }
            .sortedWith(compareByDescending<Candidate> { score(it) }.thenByDescending { it.lastPlayedAt })
        val existing = existingSmart.associateBy { it.songId }

        val keep = LinkedHashSet<String>()
        val download = ArrayList<String>()
        var bytes = 0L
        var count = 0
        // Files that must stay count against the budget first.
        for (file in existingSmart) {
            if (!rules.autoCleanup || file.songId in protectedIds) {
                keep.add(file.songId); bytes += file.sizeBytes; count++
            }
        }
        for (c in wanted) {
            if (c.songId in keep) continue
            val size = existing[c.songId]?.sizeBytes ?: c.sizeBytes
            if (count >= rules.maxSongs || bytes + size > rules.maxBytes) continue
            keep.add(c.songId); bytes += size; count++
            if (c.songId !in existing) download.add(c.songId)
        }
        // Keep other smart files while there is room; drop them only when over budget.
        val remove = ArrayList<String>()
        if (rules.autoCleanup) {
            val scores = candidates.associate { it.songId to score(it) }
            for (file in existingSmart.sortedByDescending { scores[it.songId] ?: 0.0 }) {
                if (file.songId in keep) continue
                if (count < rules.maxSongs && bytes + file.sizeBytes <= rules.maxBytes) {
                    bytes += file.sizeBytes; count++
                } else remove.add(file.songId)
            }
        }
        return Plan(download, remove)
    }
}
