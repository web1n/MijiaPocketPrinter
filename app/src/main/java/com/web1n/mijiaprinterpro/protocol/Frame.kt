package com.web1n.mijiaprinterpro.protocol

data class Frame(
    val channelId: Int,
    val interactive: Int,
    val encoding: Int,
    val arcMsgSn: Long,
    val msgSn: Long,
    val packageTotal: Int,
    val packageNum: Int,
    val body: ByteArray,
)
