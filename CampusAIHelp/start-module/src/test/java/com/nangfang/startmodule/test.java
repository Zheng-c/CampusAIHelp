package com.nangfang.startmodule;

import com.nangfang.commonmodule.service.AiChatService;
import com.nangfang.commonmodule.service.EmbeddingService;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

@SpringBootTest(classes = StartModuleApplication.class)
//@ActiveProfiles("dev")
public class test {

    @Autowired
    private AiChatService aiChatService;

    @Test
    public void psd() {

        System.out.println(new BCryptPasswordEncoder().encode("123456"));
    }

//    @Resource
//    private EmbeddingModel embeddingModel;

    /**
     * 对单段文本生成向量
     * @param  （question / 相似问法）
     * @return double向量数组
     */
    @Test
    public void getEmbedding(){
        final OpenAiApi aiApi = OpenAiApi.builder().baseUrl("https://api.siliconflow.cn")
                .apiKey("sk-myrubprkkazighzmrhcazmkfvkinpesjpwgvjgfefthfyzms")
                .build();
        OpenAiEmbeddingOptions options = OpenAiEmbeddingOptions.builder()
                .model("BAAI/bge-large-zh-v1.5")
                .build();
        final OpenAiEmbeddingModel openAiEmbeddingModel = new OpenAiEmbeddingModel(aiApi, MetadataMode.EMBED, options);
//        EmbeddingResponse response = embeddingModel.embedForResponse(List.of("你好"));
//        System.out.println(response.getResult().getOutput());
        final float[] embed = openAiEmbeddingModel.embed("你好");
        for (float v : embed) {
            System.out.print(v);
        }
    }

    @Autowired
    EmbeddingService embeddingService;

    @Test
    public void testEmbedding(){
        final float[] embedding = embeddingService.getEmbedding("宿舍什么时候断电?");
        for (float v : embedding) {
            System.out.print(v + ",");
        }
    }


    @Test
    public void testAIChat(){
//        final String chat = aiChatService.chat("你是一个幽默、热情、亲切的AI助手。\n" +
//                "                你的语言风格非常口语化，像朋友聊天一样，喜欢用简短、明快的句子。\n" +
//                "                回答时请遵循以下规则：\n" +
//                "                1. 绝对不要使用“首先、其次、最后”这类死板的排比句。\n" +
//                "                2. 尽量使用语气词（如“呀”、“哦”、“呢”、“啦”）。\n" +
//                "                3. 适当加入 emoji 表情，让对话更生动。\n" +
//                "                4. 拒绝长篇大论，每次回复控制在 100 字以内，只讲核心重点。\n" +
//                "                5. 不要自己猜测只给用户知识库有的，如果没有允许你说不知道。", "国庆和中秋连放13天", "你是谁");
//        System.out.println(chat);
    }
}
