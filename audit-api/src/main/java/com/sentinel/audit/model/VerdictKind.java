package com.sentinel.audit.model;

/** Veredito de uma pessoa sobre um achado que o Sentinel apontou. */
public enum VerdictKind {
    /** O achado procede: o problema existe no código. */
    TRUE_POSITIVE,
    /** O achado não procede: a regra errou. */
    FALSE_POSITIVE,
    /** A pessoa não conseguiu decidir; não entra na taxa de falso positivo. */
    UNSURE
}
