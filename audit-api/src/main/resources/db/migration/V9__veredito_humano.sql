-- Veredito humano sobre um achado conferido por amostragem (Mesa de decisão, tela Revisão humana).
--
-- Uma linha por (regra, arquivo, linha, quem conferiu): quem muda de ideia atualiza a própria linha.
-- Nada aqui altera achados nem supressões: o veredito só alimenta a concordância agente x pessoa e a taxa de falso positivo
-- conferido por regra. Tabela nova, nenhuma linha existente é reescrita.

CREATE SEQUENCE public.human_verdict_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

CREATE TABLE public.human_verdict (
    id bigint NOT NULL,
    decided_at timestamp(6) with time zone NOT NULL,
    file_path character varying(1000) NOT NULL,
    line_number integer NOT NULL,
    note character varying(1000),
    reviewer character varying(255) NOT NULL,
    rule_id character varying(255) NOT NULL,
    verdict character varying(20) NOT NULL,
    CONSTRAINT human_verdict_verdict_check CHECK (((verdict)::text = ANY ((ARRAY['TRUE_POSITIVE'::character varying, 'FALSE_POSITIVE'::character varying, 'UNSURE'::character varying])::text[])))
);

ALTER TABLE ONLY public.human_verdict
    ADD CONSTRAINT human_verdict_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.human_verdict
    ADD CONSTRAINT uk_human_verdict_item UNIQUE (rule_id, file_path, line_number, reviewer);
