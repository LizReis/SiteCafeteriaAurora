-- Acelera a remoção periódica das cotações vencidas no ambiente demonstrativo.
CREATE INDEX idx_cotacoes_expiracao ON cotacoes_pedido(expira_em);
