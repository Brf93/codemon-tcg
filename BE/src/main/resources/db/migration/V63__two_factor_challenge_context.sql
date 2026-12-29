-- El desafio del segundo factor queda atado a la IP que paso la contrasena.
ALTER TABLE two_factor_challenges ADD COLUMN client_ip VARCHAR(45);

-- Guarda la eleccion de "Recordarme" hecha al ingresar la contrasena.
ALTER TABLE two_factor_challenges ADD COLUMN remember_me BOOLEAN DEFAULT TRUE NOT NULL;
