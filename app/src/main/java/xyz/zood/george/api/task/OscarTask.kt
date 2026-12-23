package xyz.zood.george.api.task
// OscarTask is a queued API call. QueueConverter persists it as JSON and picks the subclass by
// apiMethod. Gson creates it without running a constructor.
abstract class OscarTask(val apiMethod: String, val accessToken: String?)
