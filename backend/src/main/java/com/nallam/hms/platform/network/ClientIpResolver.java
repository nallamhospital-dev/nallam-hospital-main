package com.nallam.hms.platform.network;

import com.nallam.hms.platform.config.HmsProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Who is really calling. Only our own Nginx (TRUSTED_PROXY_CIDR) may say so, in X-Real-IP; from
 * anyone else that header is ignored, so a client cannot fake its address past the network lock
 * (docs/ai/07, 01-platform §11).
 */
@Component
public class ClientIpResolver {

  static final String REAL_IP_HEADER = "X-Real-IP";

  private final List<Cidr> trustedProxies;

  public ClientIpResolver(HmsProperties properties) {
    this.trustedProxies =
        properties.security().trustedProxies().stream()
            .filter(s -> !s.isBlank())
            .map(Cidr::parse)
            .toList();
  }

  public InetAddress resolve(HttpServletRequest request) {
    InetAddress peer =
        IpAddresses.parse(request.getRemoteAddr())
            .orElseThrow(() -> new IllegalStateException("Request without a peer address"));
    if (trustedProxies.stream().noneMatch(proxy -> proxy.contains(peer))) {
      return peer;
    }
    Optional<InetAddress> forwarded = IpAddresses.parse(request.getHeader(REAL_IP_HEADER));
    return forwarded.orElse(peer);
  }
}
