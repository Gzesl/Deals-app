package com.example.data.remote

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * System DNS first; when the device/ISP resolver can't resolve a store domain
 * ("Unable to resolve host ... No address associated with hostname"), retry through
 * DNS-over-HTTPS (Cloudflare, then Google). The DoH endpoints are bootstrapped by IP,
 * so this works even when the local resolver is broken or filtering.
 */
class FallbackDns : Dns {

    private val bootstrapClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private val dohResolvers: List<Dns> by lazy {
        listOf(
            DnsOverHttps.Builder()
                .client(bootstrapClient)
                .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
                .bootstrapDnsHosts(
                    InetAddress.getByName("1.1.1.1"),
                    InetAddress.getByName("1.0.0.1")
                )
                .includeIPv6(false)
                .build(),
            DnsOverHttps.Builder()
                .client(bootstrapClient)
                .url("https://dns.google/dns-query".toHttpUrl())
                .bootstrapDnsHosts(
                    InetAddress.getByName("8.8.8.8"),
                    InetAddress.getByName("8.8.4.4")
                )
                .includeIPv6(false)
                .build()
        )
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val systemError = try {
            val result = Dns.SYSTEM.lookup(hostname)
            if (result.isNotEmpty()) return result
            UnknownHostException("No address for $hostname")
        } catch (e: UnknownHostException) {
            e
        }
        for (resolver in dohResolvers) {
            try {
                val result = resolver.lookup(hostname)
                if (result.isNotEmpty()) return result
            } catch (_: Exception) {
            }
        }
        throw systemError
    }
}
