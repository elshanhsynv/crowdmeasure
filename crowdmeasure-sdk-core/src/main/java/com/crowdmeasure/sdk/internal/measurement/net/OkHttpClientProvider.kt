package com.crowdmeasure.sdk.internal.measurement.net

import android.net.Network
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class OkHttpClientProvider {
    /**
     * With [network], every socket and DNS lookup goes over that network only, so a probe never
     * silently moves to another network (e.g. Wi-Fi drops and a charged SIM takes over).
     */
    fun create(network: Network? = null): OkHttpClient {
        return OkHttpClient.Builder()
            .apply {
                if (network != null) {
                    socketFactory(network.socketFactory)
                    dns(Dns { host -> network.getAllByName(host).toList() })
                }
            }
            .callTimeout(20, TimeUnit.SECONDS)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}