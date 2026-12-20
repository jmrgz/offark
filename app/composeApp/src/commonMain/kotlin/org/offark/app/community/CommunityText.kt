package org.offark.app.community

/**
 * Texts of the community pages (F80) in the app's four languages. Each visitor gets the one their browser asks for
 * (Accept-Language), else the sharing phone's: a community often mixes languages.
 */
object CommunityText {
    val languages = listOf("es", "en", "fr", "pt")

    /** First of es/en/fr/pt in an Accept-Language header, else [fallback]. */
    fun pick(acceptLanguage: String?, fallback: String): String {
        val wanted = (acceptLanguage ?: "").split(',').map { it.substringBefore(';').trim().lowercase().take(2) }
        return wanted.firstOrNull { it in languages } ?: fallback.takeIf { it in languages } ?: "en"
    }

    fun t(lang: String, key: String): String = (T[key] ?: return key).let { it[languages.indexOf(lang).coerceAtLeast(0)] }

    private val T: Map<String, List<String>> = mapOf(
        "title" to listOf("Comunidad", "Community", "Communauté", "Comunidade"),
        "intro" to listOf(
            "Tablón y tableros de este grupo. Todo se guarda solo en el móvil que comparte; nada sale a internet.",
            "This group's noticeboard and boards. Everything is kept only on the phone that shares it; nothing goes to the internet.",
            "Le tableau d’affichage et les tableaux de ce groupe. Tout est gardé uniquement sur le téléphone qui partage ; rien ne part sur internet.",
            "Mural e quadros deste grupo. Tudo fica só no celular que compartilha; nada vai para a internet.",
        ),
        "your_name" to listOf("Tu nombre", "Your name", "Votre nom", "Seu nome"),
        "save" to listOf("Guardar", "Save", "Enregistrer", "Salvar"),
        "name_hint" to listOf(
            "Se pone en lo que escribas. Se guarda en este navegador.",
            "It goes on what you write. Kept in this browser.",
            "Il apparaît sur ce que vous écrivez. Gardé dans ce navigateur.",
            "Aparece no que você escrever. Fica salvo neste navegador.",
        ),
        "anon" to listOf("Sin nombre", "No name", "Sans nom", "Sem nome"),
        "channels" to listOf("Tablón", "Noticeboard", "Tableau d’affichage", "Mural"),
        "boards" to listOf("Tableros", "Boards", "Tableaux", "Quadros"),
        "none_yet" to listOf(
            "Todavía no hay ninguno. Quien administra puede crearlos.",
            "None yet. Whoever administers can create them.",
            "Aucun pour l’instant. La personne qui administre peut en créer.",
            "Ainda não há nenhum. Quem administra pode criar.",
        ),
        "posts_n" to listOf("%d mensajes", "%d messages", "%d messages", "%d mensagens"),
        "cards_n" to listOf("%d tarjetas", "%d cards", "%d cartes", "%d cartões"),
        "posts_1" to listOf("1 mensaje", "1 message", "1 message", "1 mensagem"),
        "cards_1" to listOf("1 tarjeta", "1 card", "1 carte", "1 cartão"),
        "new_channel" to listOf("Nuevo canal del tablón", "New noticeboard channel", "Nouveau canal du tableau", "Novo canal do mural"),
        "new_board" to listOf("Nuevo tablero", "New board", "Nouveau tableau", "Novo quadro"),
        "name_field" to listOf("Nombre", "Name", "Nom", "Nome"),
        "template" to listOf("Empezar con", "Start with", "Commencer avec", "Começar com"),
        "tpl_needs" to listOf("Necesidades y ofertas", "Needs and offers", "Besoins et offres", "Necessidades e ofertas"),
        "tpl_garden" to listOf("Huerto", "Garden", "Potager", "Horta"),
        "tpl_project" to listOf("Proyecto", "Project", "Projet", "Projeto"),
        "tpl_blank" to listOf("En blanco", "Blank", "Vide", "Em branco"),
        "col_need" to listOf("Se necesita", "Needed", "Besoin", "Precisa-se"),
        "col_offer" to listOf("Se ofrece", "Offered", "Offert", "Oferece-se"),
        "col_doing" to listOf("En marcha", "In progress", "En cours", "Em andamento"),
        "col_done" to listOf("Hecho", "Done", "Fait", "Feito"),
        "col_todo" to listOf("Por hacer", "To do", "À faire", "A fazer"),
        "col_sown" to listOf("Sembrado", "Sown", "Semé", "Semeado"),
        "col_growing" to listOf("Creciendo", "Growing", "En croissance", "Crescendo"),
        "col_harvested" to listOf("Cosechado", "Harvested", "Récolté", "Colhido"),
        "create" to listOf("Crear", "Create", "Créer", "Criar"),
        "admin" to listOf("Administrar", "Administer", "Administrer", "Administrar"),
        "admin_key" to listOf("Clave de administración", "Admin key", "Clé d’administration", "Chave de administração"),
        "admin_hint" to listOf(
            "La clave sale en el móvil que comparte. Sirve para crear, configurar y borrar.",
            "The key is shown on the phone that shares. It lets you create, set up and delete.",
            "La clé s’affiche sur le téléphone qui partage. Elle permet de créer, configurer et supprimer.",
            "A chave aparece no celular que compartilha. Serve para criar, configurar e apagar.",
        ),
        "admin_on" to listOf("Estás administrando.", "You are administering.", "Vous administrez.", "Você está administrando."),
        "admin_off" to listOf("Dejar de administrar", "Stop administering", "Arrêter d’administrer", "Parar de administrar"),
        "admin_bad" to listOf("Clave incorrecta.", "Wrong key.", "Clé incorrecte.", "Chave incorreta."),
        "back" to listOf("← Volver", "← Back", "← Retour", "← Voltar"),
        "home" to listOf("Inicio", "Home", "Accueil", "Início"),
        "add_card" to listOf("Añadir tarjeta", "Add card", "Ajouter une carte", "Adicionar cartão"),
        "card_title" to listOf("Título", "Title", "Titre", "Título"),
        "card_text" to listOf("Detalles", "Details", "Détails", "Detalhes"),
        "card_who" to listOf("Responsable", "In charge", "Responsable", "Responsável"),
        "card_labels" to listOf("Etiquetas (separadas por comas)", "Labels (comma separated)", "Étiquettes (séparées par des virgules)", "Etiquetas (separadas por vírgulas)"),
        "card_due" to listOf("Fecha", "Date", "Date", "Data"),
        "column" to listOf("Columna", "Column", "Colonne", "Coluna"),
        "move" to listOf("Mover", "Move", "Déplacer", "Mover"),
        "edit" to listOf("Editar", "Edit", "Modifier", "Editar"),
        "delete" to listOf("Borrar", "Delete", "Supprimer", "Apagar"),
        "delete_board" to listOf("Borrar el tablero entero", "Delete the whole board", "Supprimer tout le tableau", "Apagar o quadro inteiro"),
        "delete_channel" to listOf("Borrar el canal entero", "Delete the whole channel", "Supprimer tout le canal", "Apagar o canal inteiro"),
        "confirm" to listOf("Escribe BORRAR para confirmar", "Type DELETE to confirm", "Tapez SUPPRIMER pour confirmer", "Digite APAGAR para confirmar"),
        "confirm_word" to listOf("BORRAR", "DELETE", "SUPPRIMER", "APAGAR"),
        "configure" to listOf("Configurar", "Set up", "Configurer", "Configurar"),
        "rename" to listOf("Cambiar nombre", "Rename", "Renommer", "Renomear"),
        "add_column" to listOf("Añadir columna", "Add column", "Ajouter une colonne", "Adicionar coluna"),
        "left" to listOf("◀", "◀", "◀", "◀"),
        "right" to listOf("▶", "▶", "▶", "▶"),
        "up" to listOf("▲", "▲", "▲", "▲"),
        "down" to listOf("▼", "▼", "▼", "▼"),
        "col_delete_note" to listOf(
            "Al borrar una columna, sus tarjetas pasan a la primera.",
            "When a column is deleted, its cards go to the first one.",
            "Quand une colonne est supprimée, ses cartes passent dans la première.",
            "Ao apagar uma coluna, os cartões passam para a primeira.",
        ),
        "write" to listOf("Escribir un mensaje", "Write a message", "Écrire un message", "Escrever uma mensagem"),
        "publish" to listOf("Publicar", "Post", "Publier", "Publicar"),
        "reply" to listOf("Responder", "Reply", "Répondre", "Responder"),
        "pin" to listOf("Fijar", "Pin", "Épingler", "Fixar"),
        "unpin" to listOf("Soltar", "Unpin", "Détacher", "Soltar"),
        "pinned" to listOf("📌 Fijado", "📌 Pinned", "📌 Épinglé", "📌 Fixado"),
        "empty_channel" to listOf("Aún no hay mensajes.", "No messages yet.", "Pas encore de messages.", "Ainda não há mensagens."),
        "not_found" to listOf("No existe (o lo han borrado).", "It does not exist (or it was deleted).", "Introuvable (ou supprimé).", "Não existe (ou foi apagado)."),
        "too_fast" to listOf(
            "Demasiados cambios seguidos. Espera un minuto.",
            "Too many changes in a row. Wait a minute.",
            "Trop de changements d’affilée. Attendez une minute.",
            "Mudanças demais seguidas. Espere um minuto.",
        ),
        "full" to listOf(
            "Se ha llenado el espacio. Quien administra puede borrar cosas viejas.",
            "The space is full. Whoever administers can delete old things.",
            "L’espace est plein. La personne qui administre peut supprimer d’anciens éléments.",
            "O espaço encheu. Quem administra pode apagar coisas antigas.",
        ),
        "expired" to listOf(
            "La página había caducado. Vuelve a intentarlo.",
            "The page had expired. Try again.",
            "La page avait expiré. Réessayez.",
            "A página tinha expirado. Tente de novo.",
        ),
        "by" to listOf("por", "by", "par", "por"),
        "edited" to listOf("editado", "edited", "modifié", "editado"),
        "from_phone" to listOf("Volver al menú de OffArk", "Back to OffArk's menu", "Retour au menu d’OffArk", "Voltar ao menu do OffArk"),
    )
}
