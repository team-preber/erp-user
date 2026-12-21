package com.preber.erpuser.auth.exception;

import com.preber.erpcommon.web.exception.BusinessException;

public class UserAuthException extends BusinessException {
    public UserAuthException(UserAuthErrorCode errorCode) {
        super(errorCode);
    }
}
