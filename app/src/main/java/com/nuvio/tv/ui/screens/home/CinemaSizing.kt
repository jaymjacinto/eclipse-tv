package com.nuvio.tv.ui.screens.home

internal enum class CinemaSize(val label: String, val factor: Float) {
    Compact("Compact", .85f), Standard("Standard",1f), Large("Large",1.20f),
    Cinematic("Cinematic",1.35f), Extra("Extra large",1.50f)
}

internal const val FILMS = "@films"
internal const val SHOWS = "@shows"
internal const val RESUME = "@resume"
internal val cinemaDefaults = mapOf(FILMS to CinemaSize.Cinematic, SHOWS to CinemaSize.Large, RESUME to CinemaSize.Large)

internal fun Map<String,CinemaSize>.sizeFor(key: String, group: String): CinemaSize =
    get(key) ?: get(group) ?: cinemaDefaults.getValue(group)
