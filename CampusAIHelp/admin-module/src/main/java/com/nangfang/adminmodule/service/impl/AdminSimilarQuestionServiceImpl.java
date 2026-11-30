package com.nangfang.adminmodule.service.impl;

import com.nangfang.adminmodule.entity.KnowledgeLog;
import com.nangfang.commonmodule.entity.SimilarQuestion;
import com.nangfang.adminmodule.entity.SimilarQuestionAddForm;
import com.nangfang.adminmodule.entity.SimilarQuestionUpdateForm;
import com.nangfang.adminmodule.mapper.KnowledgeLogMapper;
import com.nangfang.commonmodule.mapper.SimilarQuestionMapper;
import com.nangfang.adminmodule.service.AdminSimilarQuestionService;
import com.nangfang.commonmodule.service.EmbeddingService;
import com.nangfang.commonmodule.utils.CurrentUserUtil;
import jakarta.annotation.Resource;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminSimilarQuestionServiceImpl implements AdminSimilarQuestionService {

    @Resource
    private SimilarQuestionMapper similarQuestionMapper;
    @Resource
    private KnowledgeLogMapper knowledgeLogMapper;
    @Resource
    private EmbeddingService embeddingService;

    /**
     * float数组转double数组
     */
    private double[] floatToDoubleArray(float[] floats) {
        if(floats == null){
            return null;
        }
        double[] res = new double[floats.length];
        for (int i = 0; i < floats.length; i++) {
            res[i] = floats[i];
        }
        return res;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addSimilar(SimilarQuestionAddForm form) {
        Long loginUserId = CurrentUserUtil.getUserId();
        SimilarQuestion entity = new SimilarQuestion();
        BeanUtils.copyProperties(form, entity);
        //先默认状态2：向量化失败，后面成功改成1
        entity.setEmbedStatus(2);
        similarQuestionMapper.insert(entity);

        //尝试执行向量化，捕获异常
        try {
            float[] embedFloat = embeddingService.getEmbedding(form.getQuestion());
            double[] embedDouble = floatToDoubleArray(embedFloat);
            entity.setEmbedding(embedDouble);
            entity.setEmbedStatus(1);
            similarQuestionMapper.updateById(entity);
        } catch (Exception e) {
            //向量化异常，保留embed_status=2，后续管理员手动重新向量化
        }

        //写入操作日志
        KnowledgeLog log = new KnowledgeLog();
        log.setKnowledgeId(form.getKbId());
        log.setOperateType("SIMILAR_ADD");
        log.setOperatorId(loginUserId);
        log.setOperateContent("新增相似问法：" + form.getQuestion());
        knowledgeLogMapper.insert(log);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateSimilar(SimilarQuestionUpdateForm form) {
        SimilarQuestion old = similarQuestionMapper.selectById(form.getId());
        if(old == null){
            throw new RuntimeException("该相似问法记录不存在");
        }
        Long loginUserId = CurrentUserUtil.getUserId();

        SimilarQuestion updateEntity = new SimilarQuestion();
        BeanUtils.copyProperties(form, updateEntity);

        boolean questionChanged = !old.getQuestion().equals(form.getQuestion());
        if(questionChanged){
            //问题修改，重新向量化
            try{
                float[] embedFloat = embeddingService.getEmbedding(form.getQuestion());
                double[] embedDouble = floatToDoubleArray(embedFloat);
                updateEntity.setEmbedding(embedDouble);
                updateEntity.setEmbedStatus(1);
            }catch (Exception e){
                updateEntity.setEmbedStatus(2);
            }
        }else{
            //问题不变，复用旧向量与状态
            updateEntity.setEmbedding(old.getEmbedding());
            updateEntity.setEmbedStatus(old.getEmbedStatus());
        }
        similarQuestionMapper.updateById(updateEntity);

        //日志
        KnowledgeLog log = new KnowledgeLog();
        log.setKnowledgeId(form.getKbId());
        log.setOperateType("SIMILAR_EDIT");
        log.setOperatorId(loginUserId);
        log.setOperateContent("编辑相似问法：" + form.getQuestion());
        knowledgeLogMapper.insert(log);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteSimilar(Long id) {
        SimilarQuestion old = similarQuestionMapper.selectById(id);
        if(old == null){
            throw new RuntimeException("该相似问法记录不存在");
        }
        Long loginUserId = CurrentUserUtil.getUserId();
        Long kbId = old.getKbId();

        similarQuestionMapper.deleteById(id);

        KnowledgeLog log = new KnowledgeLog();
        log.setKnowledgeId(kbId);
        log.setOperateType("SIMILAR_DELETE");
        log.setOperatorId(loginUserId);
        log.setOperateContent("删除相似问法，id:" + id);
        knowledgeLogMapper.insert(log);
    }
}