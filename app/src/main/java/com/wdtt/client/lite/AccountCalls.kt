package com.wdtt.client.lite

import android.content.Context
import com.wdtt.client.stripVkUrlStatic
import com.wdtt.client.VkCallLiveness
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The calls of the signed-in VK account the tunnel runs on: one per power level step
 * (Стабильный 1, Сбалансированный 2, Максимальный 5; see PowerLevel). VK gives 10 relays
 * per call for one account and the calls' quotas are independent, so more power is more
 * calls, all on the one account.
 *
 * The calls are kept between connections. Before connecting, those VK says have ended
 * are dropped and the missing ones created, without a VK window where VK allows it.
 */
object AccountCalls {
    /** Most calls kept: the maximum level's. */
    val MAX = PowerLevel.entries.maxOf { it.calls }

    /** What happened to the calls, for the journal and the tests. */
    data class Plan(val kept: List<String>, val dropped: List<String>, val missing: Int)

    /**
     * Which of the [stored] calls to keep for [count] (those not [ended]) and how many to
     * create.
     */
    fun plan(stored: List<String>, count: Int, ended: (String) -> Boolean): Plan {
        val clean = stored.map { stripVkUrlStatic(it.trim()) }.filter { it.isNotBlank() }.distinct()
        val (dead, live) = clean.partition(ended)
        val kept = live.take(count.coerceIn(1, MAX))
        return Plan(kept, dead, count.coerceIn(1, MAX) - kept.size)
    }

    /** How a call is created; replaced in tests. */
    @Volatile internal var create: suspend (Context, Int) -> Result<List<String>> = { context, n ->
        com.wdtt.client.VkCallHashGenerator.generateHashes(context, n)
    }

    /** How a call's state is asked; replaced in tests. */
    @Volatile internal var isEnded: suspend (Context, String) -> Boolean = { context, hash ->
        VkCallLiveness.check(context, hash) is VkCallLiveness.State.Ended
    }

    /**
     * The [count] calls to connect with: the stored ones that are still alive, and new ones
     * for the rest. Fails when calls are missing and none could be created.
     */
    suspend fun ensure(context: Context, count: Int): Result<List<String>> = withContext(Dispatchers.IO) {
        val lite = LiteSettings(context)
        val stored = lite.accountCalls()
        val endedNow = stored.filter { isEnded(context, it) }.map { stripVkUrlStatic(it.trim()) }.toSet()
        val p = plan(stored, count, endedNow::contains)
        if (p.dropped.isNotEmpty()) RawLog.add("[VK] звонков завершено: ${p.dropped.size}, будут заменены")
        var calls = p.kept
        if (p.missing > 0) {
            // Nothing but a cancellation gets out of here: the callers run in the tunnel's own
            // scope, where an exception closes the app.
            val made = try {
                create(context, p.missing)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                RawLog.add("[VK] ошибка при создании звонков: ${e.javaClass.simpleName}")
                Result.failure(IllegalStateException("Не удалось создать звонок VK."))
            }
            made.onSuccess { new ->
                val clean = new.map { stripVkUrlStatic(it.trim()) }.filter { it.isNotBlank() }
                RawLog.add("[VK] звонков создано: ${clean.size}")
                calls = (calls + clean).distinct()
            }.onFailure { RawLog.add("[VK] звонки не созданы: ${it.message}") }
            // Keep what there is: the calls not needed now stay for a higher level.
            lite.saveAccountCalls((calls + stored.map { stripVkUrlStatic(it.trim()) }.filter { it !in endedNow }).distinct().take(MAX))
            if (calls.isEmpty()) {
                return@withContext Result.failure(made.exceptionOrNull() ?: IllegalStateException("Не удалось создать звонок VK."))
            }
        } else if (p.dropped.isNotEmpty()) {
            lite.saveAccountCalls(stored.map { stripVkUrlStatic(it.trim()) }.filter { it !in endedNow }.distinct())
        }
        Result.success(calls.take(count))
    }
}
