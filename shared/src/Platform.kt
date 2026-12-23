package com.github.angusholder.appstop

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
