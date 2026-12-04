package com.iminling.script.engine;

import com.iminling.script.api.ScriptCrypto;
import com.iminling.script.spi.*;

import java.time.Clock;

/** 宿主提供的能力实现，未提供的为 null。 */
record ScriptServices(
        ScriptHttpClient http,
        ScriptCrypto crypto,
        SecretProvider secrets,
        ScriptCacheStore cache,
        Clock clock) {}
