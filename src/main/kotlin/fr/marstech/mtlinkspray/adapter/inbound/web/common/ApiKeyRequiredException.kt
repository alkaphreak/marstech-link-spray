package fr.marstech.mtlinkspray.adapter.inbound.web.common

/**
 * A creation route refused for a missing or invalid API key (MLS-292). Its own type, so that only this 401 sends a
 * browser to the `/api-key` page; other `IllegalAccessException`s (a paste password, an image owner) keep theirs.
 */
class ApiKeyRequiredException(message: String?) : IllegalAccessException(message)
