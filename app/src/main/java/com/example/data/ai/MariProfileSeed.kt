package com.example.data.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.data.model.MemoryCategory
import com.example.data.model.MemoryConfidence

data class SeedMemorySpec(
    val id: String,
    val content: String,
    val category: MemoryCategory,
    val confidence: MemoryConfidence = MemoryConfidence.CONFIRMED,
    val sourceSnippet: String = "Perfil da Mari"
)

object MariSeedPreferences {
    private const val PREFS_NAME = "para_mari_seed_prefs"
    private const val KEY_PREFIX = "mari_profile_seeded_v1_"

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isSeeded(prefs: SharedPreferences, userId: String): Boolean =
        prefs.getBoolean("$KEY_PREFIX$userId", false)

    fun markSeeded(prefs: SharedPreferences, userId: String) {
        prefs.edit { putBoolean("$KEY_PREFIX$userId", true) }
    }
}

object MariProfileSeed {
    val entries: List<SeedMemorySpec> = listOf(
        SeedMemorySpec(
            id = "seed_mari_01",
            content = "Nome completo: Mariana Mesquita Carlos Gomes (Mari, Mah, Pinscher). Nasceu 12/11/1993 (33 anos), signo Escorpião, de Belo Horizonte (BH).",
            category = MemoryCategory.PESSOA
        ),
        SeedMemorySpec(
            id = "seed_mari_02",
            content = "Aparência: 1,61m, pequena, loira (cabelo natural castanho escuro), olhos castanhos; apelido na escola era 'Mariana dos Peitos'.",
            category = MemoryCategory.PESSOA
        ),
        SeedMemorySpec(
            id = "seed_mari_03",
            content = "Visual e estilo: 21 tatuagens, piercing no septo, umbigo e 3 em cada orelha. Sem estilo de roupa fixo (muda sempre). Se apresenta: 'Oi, sou a Mari!'.",
            category = MemoryCategory.PESSOA
        ),
        SeedMemorySpec(
            id = "seed_mari_04",
            content = "Família (3 pessoas): relação muito boa com a mãe (pessoa mais importante da família), 1 irmão próximo. Pai faleceu em 12/05/2009.",
            category = MemoryCategory.PESSOA
        ),
        SeedMemorySpec(
            id = "seed_mari_05",
            content = "Tem 3 cachorras de estimação: Liz, Chiara e Minnie. Cachorro é seu animal favorito.",
            category = MemoryCategory.PESSOA
        ),
        SeedMemorySpec(
            id = "seed_mari_06",
            content = "Amigos: tem muitos amigos; melhor amiga Mariana Mota e melhor amigo Hyuzinho. Valoriza confiança, conexão e odeia mentiras.",
            category = MemoryCategory.PESSOA
        ),
        SeedMemorySpec(
            id = "seed_mari_07",
            content = "Cores e flores: ama rosa e preto; não gosta de amarelo. Flor favorita é rosa. Estação favorita (e pra dormir) é o inverno. Feriado favorito: Páscoa.",
            category = MemoryCategory.PREFERENCIA
        ),
        SeedMemorySpec(
            id = "seed_mari_08",
            content = "Clima e rotina: prefere frio a calor, noite ao dia, praia à piscina, campo à cidade e ficar em casa a sair. Dia favorito: sexta. Mês: novembro.",
            category = MemoryCategory.PREFERENCIA
        ),
        SeedMemorySpec(
            id = "seed_mari_09",
            content = "Aromas: perfume favorito é Angel; cheiro favorito é óleo essencial de bergamota; cheiro de infância favorito é pipoca.",
            category = MemoryCategory.PREFERENCIA
        ),
        SeedMemorySpec(
            id = "seed_mari_10",
            content = "Comidas: favorita é lasanha; sobremesa mousse de maracujá; fruta cereja (depende da época); prefere salgado; bebida água. Odeia azeitona e fígado.",
            category = MemoryCategory.PREFERENCIA
        ),
        SeedMemorySpec(
            id = "seed_mari_11",
            content = "Curiosidade culinária: não gosta de refrigerante (algo que todo mundo gosta menos ela). Ama manga (prefere verde) com limão, sal e pimenta-do-reino.",
            category = MemoryCategory.PREFERENCIA
        ),
        SeedMemorySpec(
            id = "seed_mari_12",
            content = "Música: ama MPB/nova MPB e AnaVitória (favorita: 'Explodir'). Nunca enjoa de 'Se...' (Djavan). Não costuma ouvir música pra dormir.",
            category = MemoryCategory.PREFERENCIA
        ),
        SeedMemorySpec(
            id = "seed_mari_13",
            content = "Músicas marcantes: chora com 'I Miss You' (Miley Cyrus); lembra alguém com 'Espelhos d'Água' (Jorge Aragão e Emílio Santiago).",
            category = MemoryCategory.PREFERENCIA
        ),
        SeedMemorySpec(
            id = "seed_mari_14",
            content = "Shows e som atual: último show foi David Guetta; anda ouvindo 'Desfile Bélico' por viralizar no TikTok.",
            category = MemoryCategory.PREFERENCIA
        ),
        SeedMemorySpec(
            id = "seed_mari_15",
            content = "Filmes favoritos: Rei Leão, Harry Potter e o Prisioneiro de Azkaban (veria mil vezes), e gênero terror.",
            category = MemoryCategory.PREFERENCIA
        ),
        SeedMemorySpec(
            id = "seed_mari_16",
            content = "Filmes emocionantes: chora fácil vendo P.S. Eu Te Amo, Marley & Eu, Sempre ao Seu Lado, A Culpa é das Estrelas e A Cinco Passos de Você.",
            category = MemoryCategory.PREFERENCIA
        ),
        SeedMemorySpec(
            id = "seed_mari_17",
            content = "Séries e TV: série favorita é Vikings; reveria Grey's Anatomy do zero; desenho Três Espiãs Demais. Não vê muito anime nem YouTube.",
            category = MemoryCategory.PREFERENCIA
        ),
        SeedMemorySpec(
            id = "seed_mari_18",
            content = "Jogos e lives: jogo favorito é The Sims 3 Pets; infância marcada por CS 1.6, Tony Hawk Pro Skater 4, FIFA e Guitar Hero. Acompanha Twitch.",
            category = MemoryCategory.PREFERENCIA
        ),
        SeedMemorySpec(
            id = "seed_mari_19",
            content = "Traços pessoais: número favorito 17 (camisa do vôlei da escola), emoji mais usado 🩷, mania de estralar os dedos quando está distraída.",
            category = MemoryCategory.ASSUNTO_RECORRENTE
        ),
        SeedMemorySpec(
            id = "seed_mari_20",
            content = "Jeito de pensar: humor favorito é espontâneo e de cumplicidade. Opinião impopular: acredita que pessoas podem mudar e merecem segunda chance.",
            category = MemoryCategory.ASSUNTO_RECORRENTE
        ),
        SeedMemorySpec(
            id = "seed_mari_21",
            content = "Projeto pessoal: começou a escrever um livro de romance e drama com a amiga Mari Mota por volta de 2012 e pretende desenvolver e terminar.",
            category = MemoryCategory.ACONTECIMENTO
        ),
        SeedMemorySpec(
            id = "seed_mari_22",
            content = "Amor e romance: acredita em amor à primeira vista, é romântica e muito ciumenta. Prefere gestos de carinho e não gosta de demonstração em público.",
            category = MemoryCategory.PREFERENCIA
        ),
        SeedMemorySpec(
            id = "seed_mari_23",
            content = "Linguagem do amor: tempo de qualidade. Sente-se amada com constância, reciprocidade, inclusão na vida do outro e cuidado nos pequenos detalhes.",
            category = MemoryCategory.PREFERENCIA
        ),
        SeedMemorySpec(
            id = "seed_mari_24",
            content = "Visão de amor: ser quem realmente é sem se adaptar pra caber, com liberdade, admiração, escolha e partilha das coisas grandes e pequenas do dia.",
            category = MemoryCategory.ASSUNTO_RECORRENTE
        ),
        SeedMemorySpec(
            id = "seed_mari_25",
            content = "O que atrai e faz feliz: inteligência, bom humor, profundidade, lealdade e honestidade. Ama mensagem inesperada mostrando que lembraram dela.",
            category = MemoryCategory.PREFERENCIA
        ),
        SeedMemorySpec(
            id = "seed_mari_26",
            content = "Limites e acolhimento: perde interesse com indisponibilidade emocional, incoerência e falta de reciprocidade; traição é mentira ou sair do combinado.",
            category = MemoryCategory.ASSUNTO_RECORRENTE
        ),
        SeedMemorySpec(
            id = "seed_mari_27",
            content = "Quando está triste: gosta de ser escutada. Encontro perfeito e presente ideal dependem mais da conexão e de mostrar que pensou nela.",
            category = MemoryCategory.PREFERENCIA
        )
    )
}
