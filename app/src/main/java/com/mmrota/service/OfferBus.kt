package com.mmrota.service

import com.mmrota.data.model.RideOffer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object OfferBus {
    private val _offers = MutableSharedFlow<RideOffer>(replay = 1, extraBufferCapacity = 8)
    val offers = _offers.asSharedFlow()

    fun publish(offer: RideOffer) {
        _offers.tryEmit(offer)
    }
}