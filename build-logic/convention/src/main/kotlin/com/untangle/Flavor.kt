package com.untangle

import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension

enum class FlavorDimension { env }

/** [applicationIdSuffix]는 application 모듈에서만 의미가 있다 — 라이브러리는 이름·차원만 공유한다. */
enum class UntangleFlavor(val dimension: FlavorDimension, val applicationIdSuffix: String? = null) {
    dev(FlavorDimension.env, ".dev"),
    prod(FlavorDimension.env),
}

internal fun ApplicationExtension.configureFlavors() {
    flavorDimensions += FlavorDimension.env.name
    productFlavors {
        UntangleFlavor.values().forEach { flavor ->
            register(flavor.name) {
                dimension = flavor.dimension.name
                flavor.applicationIdSuffix?.let { applicationIdSuffix = it }
            }
        }
    }
}

internal fun LibraryExtension.configureFlavors() {
    flavorDimensions += FlavorDimension.env.name
    productFlavors {
        UntangleFlavor.values().forEach { flavor ->
            register(flavor.name) { dimension = flavor.dimension.name }
        }
    }
}
