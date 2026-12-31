package com.mygenshin.app.data.ptc

import com.mygenshin.core.model.suspendRunCatching
import com.mygenshin.core.network.BwikiApiClient
import com.mygenshin.core.network.MiyousheCommunityClient
import com.mygenshin.core.ptc.PtcHostToolOutcome
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class PtcCommunityTools(
    private val bwikiClient: BwikiApiClient,
    private val communityClient: MiyousheCommunityClient,
) {
    suspend fun searchEncyclopedia(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "term", "title")
        val limit = (args.int("limit") ?: 6).coerceIn(1, 10)
        if (query.isBlank()) {
            return PtcHostToolOutcome("""{"query":"","count":0,"items":[]}""", "空百科查询")
        }
        return suspendRunCatching {
            val hits = bwikiClient.searchPages(query, limit)
            val payload = buildJsonObject {
                put("source", "BWIKI (wiki.biligame.com/ys)")
                put("query", query)
                put("count", hits.size)
                put(
                    "items",
                    buildJsonArray {
                        hits.forEach { hit ->
                            add(
                                buildJsonObject {
                                    put("title", hit.title)
                                    put("snippet", hit.snippet)
                                },
                            )
                        }
                    },
                )
            }.toString()
            PtcHostToolOutcome(payload, "百科命中 ${hits.size} 篇")
        }.getOrElse { err ->
            PtcHostToolOutcome(
                buildJsonObject {
                    put("status", "fetch_failed")
                    put("error", err.message ?: "BWIKI 搜索失败")
                    put("items", buildJsonArray {})
                }.toString(),
                "百科搜索失败",
                isError = true,
            )
        }
    }

    suspend fun getEncyclopediaPage(args: JsonObject?): PtcHostToolOutcome {
        val title = args.str("title", "query", "page")
        val keyword = args.str("keyword")
        val section = args.str("section")
        val offset = (args.int("offset") ?: 0).coerceAtLeast(0)
        val maxChars = (args.int("max_chars", "maxChars") ?: 14_000).coerceIn(500, 32_000)
        if (title.isBlank()) {
            return ptcError("请提供 BWIKI 词条标题 title", "缺少词条标题")
        }
        return suspendRunCatching {
            val excerpt = bwikiClient.fetchPageContent(
                title = title,
                keyword = keyword,
                section = section,
                offset = offset,
                maxChars = maxChars,
            )
            val payload = buildJsonObject {
                put("source", "BWIKI (wiki.biligame.com/ys)")
                put("title", excerpt.title)
                if (excerpt.matchedKeyword.isNotBlank()) put("keyword", excerpt.matchedKeyword)
                put("offset", excerpt.offset)
                excerpt.nextOffset?.let { put("next_offset", it) }
                put("total_chars", excerpt.totalChars)
                put("truncated", excerpt.truncated)
                if (excerpt.sections.isNotEmpty()) {
                    put(
                        "sections",
                        buildJsonArray {
                            excerpt.sections.forEach { s ->
                                add(
                                    buildJsonObject {
                                        put("heading", s.heading)
                                        put("offset", s.offset)
                                        put("length", s.length)
                                    },
                                )
                            }
                        },
                    )
                }
                put("content", excerpt.content)
            }.toString()
            PtcHostToolOutcome(payload, "百科：${excerpt.title}")
        }.getOrElse { err ->
            PtcHostToolOutcome(
                buildJsonObject {
                    put("status", "fetch_failed")
                    put("title", title)
                    put("error", err.message ?: "读取 BWIKI 词条失败")
                }.toString(),
                "读取百科失败",
                isError = true,
            )
        }
    }

    suspend fun searchObc(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "term", "title")
        val limit = (args.int("limit") ?: 6).coerceIn(1, 10)
        if (query.isBlank()) {
            return PtcHostToolOutcome("""{"query":"","count":0,"items":[]}""", "空观测枢查询")
        }
        return suspendRunCatching {
            val hits = communityClient.searchObcWiki(query, limit)
            val payload = buildJsonObject {
                put("source", "米游社观测枢 Wiki")
                put("query", query)
                put("count", hits.size)
                put(
                    "items",
                    buildJsonArray {
                        hits.forEach { hit ->
                            add(
                                buildJsonObject {
                                    put("id", hit.id)
                                    put("title", hit.title)
                                    if (hit.summary.isNotBlank()) put("summary", hit.summary)
                                    if (hit.channel.isNotBlank()) put("channel", hit.channel)
                                },
                            )
                        }
                    },
                )
            }.toString()
            PtcHostToolOutcome(payload, "观测枢命中 ${hits.size} 条")
        }.getOrElse { err ->
            PtcHostToolOutcome(
                buildJsonObject {
                    put("status", "fetch_failed")
                    put("query", query)
                    put("count", 0)
                    put("error", err.message ?: "观测枢搜索失败")
                    put("items", buildJsonArray {})
                }.toString(),
                "观测枢搜索失败",
                isError = true,
            )
        }
    }

    suspend fun getObcEntry(args: JsonObject?): PtcHostToolOutcome {
        val id = args.str("id", "entry_id", "entryId")
        val keyword = args.str("keyword")
        val offset = (args.int("offset") ?: 0).coerceAtLeast(0)
        val maxChars = (args.int("max_chars", "maxChars") ?: 10_000).coerceIn(500, 32_000)
        if (id.isBlank()) {
            return ptcError("请提供观测枢词条 id", "缺少词条 ID")
        }
        return suspendRunCatching {
            val excerpt = communityClient.fetchObcEntry(
                entryId = id,
                keyword = keyword,
                offset = offset,
                maxChars = maxChars,
            )
            val payload = buildJsonObject {
                put("source", "米游社观测枢 Wiki")
                put("id", excerpt.id)
                put("title", excerpt.title)
                if (excerpt.desc.isNotBlank()) put("desc", excerpt.desc)
                put("offset", excerpt.offset)
                excerpt.nextOffset?.let { put("next_offset", it) }
                put("total_chars", excerpt.totalChars)
                put("truncated", excerpt.truncated)
                put("content", excerpt.content)
            }.toString()
            PtcHostToolOutcome(payload, "观测枢：${excerpt.title}")
        }.getOrElse { err ->
            PtcHostToolOutcome(
                buildJsonObject {
                    put("status", "fetch_failed")
                    put("id", id)
                    put("error", err.message ?: "读取观测枢词条失败")
                }.toString(),
                "读取观测枢失败",
                isError = true,
            )
        }
    }

    suspend fun searchPosts(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "keyword", "term")
        val limit = (args.int("limit") ?: 6).coerceIn(1, 10)
        if (query.isBlank()) {
            return PtcHostToolOutcome("""{"query":"","count":0,"items":[]}""", "空社区查询")
        }
        return suspendRunCatching {
            val hits = communityClient.searchCommunityPosts(query, limit)
            val payload = buildJsonObject {
                put("source", "米游社原神社区")
                put("query", query)
                put("count", hits.size)
                put(
                    "items",
                    buildJsonArray {
                        hits.forEach { hit ->
                            add(
                                buildJsonObject {
                                    put("post_id", hit.postId)
                                    put("title", hit.title)
                                    if (hit.author.isNotBlank()) put("author", hit.author)
                                    put("likes", hit.likes)
                                    put("replies", hit.replies)
                                    if (hit.snippet.isNotBlank()) put("snippet", hit.snippet)
                                },
                            )
                        }
                    },
                )
            }.toString()
            PtcHostToolOutcome(payload, "社区命中 ${hits.size} 帖")
        }.getOrElse { err ->
            PtcHostToolOutcome(
                buildJsonObject {
                    put("status", "fetch_failed")
                    put("query", query)
                    put("count", 0)
                    put("error", err.message ?: "米游社帖子搜索失败")
                    put("items", buildJsonArray {})
                }.toString(),
                "社区搜索失败",
                isError = true,
            )
        }
    }

    suspend fun getPost(args: JsonObject?): PtcHostToolOutcome {
        val postId = args.str("post_id", "postId", "id")
        val keyword = args.str("keyword")
        val offset = (args.int("offset") ?: 0).coerceAtLeast(0)
        val maxChars = (args.int("max_chars", "maxChars") ?: 10_000).coerceIn(500, 32_000)
        if (postId.isBlank()) {
            return ptcError("请提供米游社帖子 post_id", "缺少帖子 ID")
        }
        return suspendRunCatching {
            val excerpt = communityClient.fetchCommunityPost(
                postId = postId,
                keyword = keyword,
                offset = offset,
                maxChars = maxChars,
            )
            val payload = buildJsonObject {
                put("source", "米游社原神社区")
                put("post_id", excerpt.postId)
                put("title", excerpt.title)
                if (excerpt.author.isNotBlank()) put("author", excerpt.author)
                put("likes", excerpt.likes)
                put("replies", excerpt.replies)
                put("offset", excerpt.offset)
                excerpt.nextOffset?.let { put("next_offset", it) }
                put("total_chars", excerpt.totalChars)
                put("truncated", excerpt.truncated)
                put("content", excerpt.content)
            }.toString()
            PtcHostToolOutcome(payload, "帖子：${excerpt.title.take(18)}")
        }.getOrElse { err ->
            PtcHostToolOutcome(
                buildJsonObject {
                    put("status", "fetch_failed")
                    put("post_id", postId)
                    put("error", err.message ?: "读取米游社帖子失败")
                }.toString(),
                "读取帖子失败",
                isError = true,
            )
        }
    }

    suspend fun searchAll(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "keyword", "term")
        val limit = (args.int("limit") ?: 5).coerceIn(1, 8)
        if (query.isBlank()) {
            return PtcHostToolOutcome("""{"query":"","count":0,"bwiki":[],"obc":[],"miyoushe_posts":[]}""", "空联合检索")
        }
        return coroutineScope {
            val bwikiDef = async { suspendRunCatching { bwikiClient.searchPages(query, limit) }.getOrDefault(emptyList()) }
            val obcDef = async { suspendRunCatching { communityClient.searchObcWiki(query, limit) }.getOrDefault(emptyList()) }
            val postsDef = async { suspendRunCatching { communityClient.searchCommunityPosts(query, limit) }.getOrDefault(emptyList()) }
            val bwikiHits = bwikiDef.await()
            val obcHits = obcDef.await()
            val postHits = postsDef.await()
            val total = bwikiHits.size + obcHits.size + postHits.size
            val payload = buildJsonObject {
                put("query", query)
                put("count", total)
                put(
                    "bwiki",
                    buildJsonArray {
                        bwikiHits.forEach { hit ->
                            add(
                                buildJsonObject {
                                    put("title", hit.title)
                                    put("snippet", hit.snippet)
                                },
                            )
                        }
                    },
                )
                put(
                    "obc",
                    buildJsonArray {
                        obcHits.forEach { hit ->
                            add(
                                buildJsonObject {
                                    put("id", hit.id)
                                    put("title", hit.title)
                                    if (hit.summary.isNotBlank()) put("summary", hit.summary)
                                    if (hit.channel.isNotBlank()) put("channel", hit.channel)
                                },
                            )
                        }
                    },
                )
                put(
                    "miyoushe_posts",
                    buildJsonArray {
                        postHits.forEach { hit ->
                            add(
                                buildJsonObject {
                                    put("post_id", hit.postId)
                                    put("title", hit.title)
                                    if (hit.author.isNotBlank()) put("author", hit.author)
                                    put("likes", hit.likes)
                                    put("replies", hit.replies)
                                    if (hit.snippet.isNotBlank()) put("snippet", hit.snippet)
                                },
                            )
                        }
                    },
                )
            }.toString()
            PtcHostToolOutcome(payload, "三源联合命中 $total 条")
        }
    }
}
