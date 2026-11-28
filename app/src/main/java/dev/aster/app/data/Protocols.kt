package dev.aster.app.data

/**
 * Maps Mihomo proxy types to the labels people see on airport panels.
 * The core reports values such as "socks5", "shadowsocks", "hysteria2".
 */
fun protocolLabel(type: String): String = when (type.trim().lowercase()) {
    "socks5", "socks" -> "SOCKS5"
    "shadowsocks", "ss" -> "Shadowsocks"
    "ssr", "shadowsocksr" -> "ShadowsocksR"
    "vmess" -> "VMess"
    "vless" -> "VLESS"
    "trojan" -> "Trojan"
    "hysteria" -> "Hysteria"
    "hysteria2", "hy2" -> "Hysteria2"
    "tuic" -> "TUIC"
    "wireguard" -> "WireGuard"
    "snell" -> "Snell"
    "mieru" -> "Mieru"
    "anytls" -> "AnyTLS"
    "ssh" -> "SSH"
    "http" -> "HTTP"
    "https" -> "HTTPS"
    "direct" -> "DIRECT"
    "reject", "reject-drop" -> "REJECT"
    "dns" -> "DNS"
    "selector" -> "Selector"
    "urltest" -> "URLTest"
    "fallback" -> "Fallback"
    "loadbalance" -> "LoadBalance"
    "relay" -> "Relay"
    else -> type.ifBlank { "未知" }
}