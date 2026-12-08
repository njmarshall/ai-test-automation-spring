package com.njmarshall.aitest.shared.evaluation;

/** Unchecked failure while scoring generated tests, e.g. the judge returned unparseable output. */
public class EvaluationException extends RuntimeException {

    public EvaluationException(String message, Throwable cause) {
        super(message, cause);
    }
}
