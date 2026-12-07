-- Ano letivo: período de atividades de cada ano (ex.: 2027 de 01/02 a 17/12).
-- Fora dele não há chamada (nem pendência, nem dia de suspensão).
--
-- Só cria a tabela, vazia: ano sem linha aqui vale de 01/01 a 31/12, exatamente
-- como o sistema funcionava antes. Nenhum dado existente é alterado.

CREATE TABLE IF NOT EXISTS adra.ano_letivo (
    ano             smallint PRIMARY KEY,
    inicio          date     NOT NULL,
    fim             date     NOT NULL,
    alterado_por_id bigint   REFERENCES adra.usuario (usuario_id),
    criado_em       timestamp with time zone NOT NULL DEFAULT now(),
    atualizado_em   timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT ck_ano_letivo_ano CHECK (ano BETWEEN 2000 AND 2100),
    CONSTRAINT ck_ano_letivo_datas CHECK (
        fim > inicio
        AND EXTRACT(YEAR FROM inicio) = ano
        AND EXTRACT(YEAR FROM fim) = ano
    )
);

ALTER TABLE adra.ano_letivo ENABLE ROW LEVEL SECURITY;
