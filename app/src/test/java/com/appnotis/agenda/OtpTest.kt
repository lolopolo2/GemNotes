package com.appnotis.agenda

import com.appnotis.agenda.widget.OtpDetector
import org.junit.Assert.assertEquals
import org.junit.Test

/** Correos y SMS con la forma real de cada empresa (datos inventados). */
class OtpTest {
    private fun check(expected: String?, text: String) = assertEquals(text, expected, OtpDetector.find(text)?.code)

    @Test fun blizzard() = check(
        "KTR7WQ",
        """
        Verificación de cuenta de Battle.net
        ¡Hola! Tu BattleTag#21345 es la de Battle.Net, el mundo épico al alcance de tu mano.
        Este es el código que necesitas:
        KTR7WQ
        Hola, Jugador:
        Hemos recibido una solicitud de seguridad de tu cuenta de Battle.net. Utiliza el código anterior para verificar tu acceso a la cuenta.
        Blizzard Entertainment
        Activision Blizzard UK Ltd, edificio Ampersand, calle Wardour 178, Londres W1F 8FY, Reino Unido
        """.trimIndent(),
    )

    @Test fun conLetras() {
        check("KXQTRM", "Tu código de acceso\nIntroduce este código:\nKXQTRM\nCaduca en 10 minutos")
        check("A1B2C3", "Your verification code is A1B2C3.")
        check("ABC-DEF", "Slack confirmation code: ABC-DEF")
        check("x7k9p2", "Tu código de verificación es: x7k9p2")
        check("sparo-mivak-lumi", "Tu código de inicio de sesión\nCopia y pega este código temporal:\nsparo-mivak-lumi")
        check("7H2K-99QP", "Código de seguridad\n7H2K-99QP\nSi no has sido tú, ignora este mensaje")
        check("RT5XK", "Steam\nHola, pepe12345:\nEste es el código de Steam Guard que necesitas para acceder a la cuenta:\nRT5XK")
    }

    @Test fun conCifras() {
        check("482 913", "Tu código de verificación es 482913")
        check("482 913", "482913 es tu código de Instagram")
        check("482 913", "Usa 482913 para verificar tu cuenta de Microsoft")
        check("482 913", "G-482913 es tu código de verificación de Google.")
        check("482 913", "Tu código de 6 dígitos es: 482913. Caduca en 10 min")
        check("482 913", "Tu código\n4 8 2 9 1 3\nNo lo compartas")
        check("482 913", "Código de verificación: *482913*")
        check("482-913".replace("-", " "), "WhatsApp code: 482-913")
        check("482 913", "Código:482913")
        check("7391", "BBVA: clave 7391 para confirmar tu compra. Caduca en 5 minutos")
        check("7391", "7391 es tu código de Uber. No lo compartas.")
        check("839 201", "Compra de 45,90 € con tu tarjeta 5521 en AMAZON. Código 839201 para autorizarla")
        check("839 201", "Compra con la tarjeta terminada en 5521. Para confirmar, introduce el código de seguridad 839201")
    }

    /** Números que están antes que el código y no lo son. */
    @Test fun noSeConfunde() {
        check("482 913", "Verifica tu correo\nHola, usuario 77812345\nPedido 40281123 del 16/12/2026\nTu código es\n482913\nLlama al 900 123 456 si tienes dudas\nCalle Mayor 1234, 28001 Madrid\n© 2026")
        check("482 913", "Alerta de inicio de sesión\nFecha: 23/12/2026 18:4512\nTeléfono: 612 345 678\nCódigo de verificación\n482913\nhttps://example.com/v?code=999888")
        check("QW34RT", "Confirma tu cuenta\nHola, david2004:\nIntroduce el código QW34RT en la aplicación.\nCódigo postal 28001")
    }

    @Test fun mejorNada() {
        check(null, "Tu pedido 40281123 ha salido")
        check(null, "Factura de 2026 disponible")
        check(null, "Usa el código NAVIDAD20 y llévate un 20 % de descuento")
        check(null, "Nuevo inicio de sesión en tu cuenta\nHola, Jugador#21345\nSi no has sido tú, cambia la contraseña. Tu número de cliente es 77812345")
        check(null, "Tu código de seguimiento es 7781234512")
        check(null, "Código postal: 28001")
        check(null, "Tu código de verificación llegará pronto.\nVERIFICAR\nCalle Wardour 1788")
        check(null, "Novedades de seguridad\nHemos publicado Android 17 y 1500 mejoras")
    }
}
