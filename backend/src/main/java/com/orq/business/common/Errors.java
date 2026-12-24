package com.orq.business.common;

import org.springframework.dao.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;

@RestControllerAdvice
class Errors {
    @ExceptionHandler({DataIntegrityViolationException.class,EmptyResultDataAccessException.class})
    @ResponseStatus(HttpStatus.CONFLICT)
    void conflict() {}
    @ExceptionHandler({org.springframework.web.bind.MethodArgumentNotValidException.class,
        org.springframework.http.converter.HttpMessageNotReadableException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    void invalidInput() {}
}
