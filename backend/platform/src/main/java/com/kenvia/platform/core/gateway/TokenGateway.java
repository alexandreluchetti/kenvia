package com.kenvia.platform.core.gateway;

import com.kenvia.platform.core.domain.AccessToken;
import com.kenvia.platform.core.domain.User;

public interface TokenGateway {

    AccessToken issue(User user);
}
