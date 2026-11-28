package com.yash.jarvis.router

/**
 * `\b` is ASCII-only on the JVM, so it fails next to Hindi (Devanagari) letters and matras.
 * This builds regexes where `\b` is replaced by a Unicode-aware word boundary.
 */
private const val W = """[\p{L}\p{M}\p{N}_]"""
private const val UNICODE_BOUNDARY = """(?:(?<!$W)(?=$W)|(?<=$W)(?!$W))"""

fun ure(pattern: String, vararg options: RegexOption): Regex =
    Regex(pattern.replace("\\b", UNICODE_BOUNDARY), options.toSet())
