package com.jss.bitchat.core.domain.service

/** Platform notification bridge for an incoming mesh voice call. */
interface IncomingCallNotifier {
    fun showIncomingCall(callId: String, callerName: String)
    fun dismissIncomingCall(callId: String)
}
