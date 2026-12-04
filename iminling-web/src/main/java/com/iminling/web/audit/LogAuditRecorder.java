package com.iminling.web.audit;

import com.iminling.common.json.JsonUtil;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 以 JSON 输出到应用日志。 */
public class LogAuditRecorder implements AuditRecorder {
    private static final Logger LOG = LoggerFactory.getLogger(LogAuditRecorder.class);

    @Override
    public void record(AuditRecord record) {
        LOG.info("{}", JsonUtil.obj2Str(record));
    }
}
