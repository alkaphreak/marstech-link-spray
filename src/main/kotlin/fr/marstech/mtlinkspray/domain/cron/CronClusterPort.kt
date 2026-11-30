package fr.marstech.mtlinkspray.domain.cron

/** The instances enabling cron agree on one lease holder, the only one that schedules jobs (ADR 0008, step B). */
interface CronClusterPort {
    /** Takes or renews the scheduling lease; true while this instance holds it, false on any doubt. */
    fun holdLease(): Boolean

    /** Tells the lease holder, wherever it runs, that job [jobId] was written or deleted. Best effort. */
    fun publishChanged(jobId: String)

    /** Registers the handler of [publishChanged] events. */
    fun onChanged(handler: (String) -> Unit)
}

/** One instance without NATS: it always holds the lease and reschedules its own edits. */
object LocalCronCluster : CronClusterPort {
    override fun holdLease() = true
    override fun publishChanged(jobId: String) = Unit
    override fun onChanged(handler: (String) -> Unit) = Unit
}
