package app.lifelog.domain

enum class LifelogFeature(val label: String, val subtitle: String) {
    JOURNAL("Daily journal", "Write and revisit your days"),
    MEMORIES("Media memories", "Photos, videos and voice notes"),
    MOOD("Mood tracker", "Record how each day felt"),
    TIMELINE("Life timeline", "Milestones and meaningful moments"),
    CAPSULES("Time capsules", "Seal memories for a future date"),
    GOALS("Goals & habits", "Track routines and progress"),
    DREAMS("Dream journal", "Capture dreams after waking"),
    TRAVEL("Travel diary", "Places, trips and travel notes"),
    INSIGHTS("Life insights", "Private, rule-based statistics"),
    LEGACY("Digital legacy", "Prepare an encrypted archive"),
    TASKS("Tasks & reminders", "Plan work, deadlines and follow-ups"),
    FINANCES("Income & expenses", "Track money in, money out and budgets"),
    NOTES("Quick notes", "Capture ideas and useful information"),
    BOOKMARKS("Bookmarks", "Save, organize and revisit useful links")
}
