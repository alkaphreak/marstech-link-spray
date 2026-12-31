package fr.marstech.mtlinkspray.adapter.inbound.web.common

/** Header carrying a raw API key (`{keyId}.{secret}`) on every API route that takes one. */
const val API_KEY_HEADER = "X-Api-Key"

/** Request attribute in which the API key gate leaves the id of the key it checked (MLS-295). */
const val API_KEY_ID_ATTRIBUTE = "fr.marstech.mtlinkspray.apiKeyId"
