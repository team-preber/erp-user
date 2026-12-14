package com.preber.erpuser.user.exception;

import com.preber.erpcommon.web.exception.BusinessException;

public class UserException extends BusinessException {
    public UserException(UserErrorCode errorCode) {
        super(errorCode);
    }
}
