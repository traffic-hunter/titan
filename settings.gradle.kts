rootProject.name = "titan"

include("bootstrap")
include("core")
include("monitor")
include("monitor-otel")
include("titan-stomp")
include("titan-client")

include("benchmark")
include("benchmark:jmh")
include("benchmark:perf-test")
include("benchmark:stability-fixture")
include("dispatch")
include("titan-spring-client")
include("smoke-test")
include("smoke-test:smoke-spring")
include("smoke-test:smoke-titan")
include("incubator")
