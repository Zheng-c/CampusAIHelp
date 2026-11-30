package com.nangfang.adminmodule.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.nangfang.adminmodule.dto.*;
import com.nangfang.adminmodule.entity.*;
import com.nangfang.commonmodule.dto.UpdateCategoryDTO;
import com.nangfang.commonmodule.mapper.AdminCategoryMapper;
import com.nangfang.commonmodule.entity.Category;
import com.nangfang.commonmodule.mapper.AdminKnowledgeMapper;
import com.nangfang.adminmodule.mapper.KnowledgeLogMapper;
import com.nangfang.commonmodule.mapper.SimilarQuestionMapper;
import com.nangfang.adminmodule.service.AdminKnowledgeService;
import com.nangfang.adminmodule.vo.*;
import com.nangfang.commonmodule.contants.MessageConstant;
import com.nangfang.commonmodule.entity.Knowledge;
import com.nangfang.commonmodule.entity.SimilarQuestion;
import com.nangfang.commonmodule.service.EmbeddingService;
import com.nangfang.commonmodule.utils.CurrentUserUtil;
import com.nangfang.commonmodule.vo.CategoryOptionsVO;
import com.nangfang.commonmodule.vo.CategoryVO;
import com.nangfang.commonmodule.vo.KnowledgeVO;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class AdminKnowledgeServiceImpl implements AdminKnowledgeService {

    private AdminCategoryMapper adminCategoryMapper;
    private EmbeddingService embeddingService;
    private AdminKnowledgeMapper adminKnowledgeMapper;
    private SimilarQuestionMapper similarQuestionMapper;
    private KnowledgeLogMapper knowledgeLogMapper;

    public AdminKnowledgeServiceImpl(AdminCategoryMapper adminCategoryMapper, EmbeddingService embeddingService, AdminKnowledgeMapper adminKnowledgeMapper, SimilarQuestionMapper similarQuestionMapper, KnowledgeLogMapper knowledgeLogMapper) {
        this.adminCategoryMapper = adminCategoryMapper;
        this.embeddingService = embeddingService;
        this.adminKnowledgeMapper = adminKnowledgeMapper;
        this.similarQuestionMapper = similarQuestionMapper;
        this.knowledgeLogMapper = knowledgeLogMapper;
    }

    @Override
    public IPage<CategoryVO> categoryPage(CategoryListPageDTO categoryListPageDTO) {
//      获取一个page对象，将分页信息传入
        Page<CategoryVO> page = new Page<CategoryVO>(categoryListPageDTO.pageNum(),categoryListPageDTO.pageSize());
        return adminCategoryMapper.selectCategoryPage(page,categoryListPageDTO.status());
    }

    @Override
    public List<CategoryOptionsVO> categoryOptions() {
        List<CategoryOptionsVO> list = adminCategoryMapper.selectCategoryByStatus();
        return list;
    }

    @Override
    public void addCategory(CategoryDTO categoryDTO) {
        //业务规则：分类名称不可重复
        LambdaQueryWrapper<Category> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Category::getName, categoryDTO.name());
        Long count = adminCategoryMapper.selectCount(wrapper);
        if(count > 0){
            throw new RuntimeException("分类名称已存在，请勿重复添加");
        }
        Category category = new Category();
        //本版本只做一级分类，强制parentId置null，防止前端乱传
        category.setParentId(null);
        category.setName(categoryDTO.name());
        category.setSort(categoryDTO.sort());
        category.setStatus(categoryDTO.status());
        adminCategoryMapper.insert(category);
    }

    @Override
    public void update(UpdateCategoryDTO updateCategoryDTO) {
        final Category category = adminCategoryMapper.selectById(updateCategoryDTO.id());
        if(category == null){
            throw new RuntimeException("该分类不存在");
        }

        Category category1 = adminCategoryMapper.selectByName(updateCategoryDTO.name());
        if(category1 != null && category1.getId() != updateCategoryDTO.id()){
            throw new RuntimeException("分类名称已存在");
        }


        adminCategoryMapper.updateByCId(updateCategoryDTO);
    }

    @Override
    public void delete(Integer id) {
        final Category category = adminCategoryMapper.selectById(id);
        if(category == null){
            throw new RuntimeException(MessageConstant.CATEGORY_NOT_FOUND);
        }

        adminKnowledgeMapper.deleteById(id);
    }



    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addKnowledge(AddKnowledgeDTO addKnowledgeDTO) {

        float[] question = embeddingService.getEmbedding(addKnowledgeDTO.question());
        List<Double> doubleList = new ArrayList<>();
        for (float v : question) {
            doubleList.add((double) v);
        }
        Knowledge knowledge = new Knowledge();
        knowledge.setEmbedStatus(1);
        knowledge.setAnswer(addKnowledgeDTO.answer());
        knowledge.setQuestion(addKnowledgeDTO.question());
        knowledge.setCategoryId(addKnowledgeDTO.categoryId());
        knowledge.setKeywords(addKnowledgeDTO.keywords());
        knowledge.setPriority(addKnowledgeDTO.priority());
        knowledge.setEmbedding(doubleList);
        knowledge.setHitCount(0L);
        knowledge.setCreateBy(CurrentUserUtil.getUserId());
        knowledge.setUpdateBy(CurrentUserUtil.getUserId());
        knowledge.setStatus(1);

        int k_id = adminKnowledgeMapper.insert(knowledge);

        //=====新增知识库日志片段====
        KnowledgeLog addLog = new KnowledgeLog();
        addLog.setKnowledgeId((long) k_id);
        addLog.setOperateType("ADD");
        addLog.setOperatorId(CurrentUserUtil.getUserId());
        addLog.setOperateContent("新增知识库条目");
        knowledgeLogMapper.insert(addLog);
    }

    @Override
    public IPage<KnowledgeVO> KnowledgeList(KnowledgeListDTO knowledgeListDTO) {
        Page<KnowledgeVO> page = new Page<>(knowledgeListDTO.pageNum(), knowledgeListDTO.pageSize());
        return adminKnowledgeMapper.selectKnowledgeList(page,knowledgeListDTO.categoryId()
        ,knowledgeListDTO.keyword(),knowledgeListDTO.status()
        ,knowledgeListDTO.embedStatus());
    }

    @Override
    public AdminKnowledgeDetailVO getAdminDetailById(Long id) {
        //1 查询主知识
        Knowledge knowledge = adminKnowledgeMapper.selectById(id);
        if(knowledge == null){
            throw new RuntimeException("该知识库数据不存在");
        }
        //2 查询相似问法子表
        LambdaQueryWrapper<SimilarQuestion> wrapper = Wrappers.lambdaQuery();
        wrapper.eq(SimilarQuestion::getKbId, id);
        List<SimilarQuestion> similarList = similarQuestionMapper.selectList(wrapper);

        //3 查询分类名称
        Category category = adminCategoryMapper.selectById(knowledge.getCategoryId());

        //4 组装VO
        AdminKnowledgeDetailVO detailVO = new AdminKnowledgeDetailVO();
        BeanUtils.copyProperties(knowledge, detailVO);
        if(category != null){
            detailVO.setCategory(category.getName());
        }

        //组装相似问法VO集合
        List<AdminSimilarQuestionVO> similarVOList = similarList.stream().map(item -> {
            AdminSimilarQuestionVO sVo = new AdminSimilarQuestionVO();
            BeanUtils.copyProperties(item, sVo);
            return sVo;
        }).collect(Collectors.toList());

        detailVO.setSimilarQuestionList(similarVOList);
        return detailVO;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateKnowledge(KnowledgeUpdateForm form) {
        // 查询原有记录
        Knowledge oldEntity = adminKnowledgeMapper.selectById(form.getId());
        if(oldEntity == null){
            throw new RuntimeException("知识库记录不存在");
        }

        Long loginUserId = CurrentUserUtil.getUserId();

        Knowledge updateEntity = new Knowledge();
        BeanUtils.copyProperties(form, updateEntity);
        updateEntity.setUpdateBy(loginUserId);

        boolean questionChanged = !oldEntity.getQuestion().equals(form.getQuestion());

        if(questionChanged){
            // 标准问题修改：重新生成向量
            float[] embeddingFloat = embeddingService.getEmbedding(form.getQuestion());
            List<Double> doubleList = new ArrayList<>();
            for (float v : embeddingFloat) {
                doubleList.add((double) v);
            }
            updateEntity.setEmbedding(doubleList);
            updateEntity.setEmbedStatus(1);
        }else{
            // question没有改动，保留原来向量和embedStatus
            updateEntity.setEmbedding(oldEntity.getEmbedding());
            updateEntity.setEmbedStatus(oldEntity.getEmbedStatus());
        }

        adminKnowledgeMapper.updateById(updateEntity);

        // =========写入知识库操作日志=========
        KnowledgeLog log = new KnowledgeLog();
        log.setKnowledgeId(form.getId());
        log.setOperateType("EDIT");
        log.setOperatorId(loginUserId);
        log.setOperateContent("编辑知识库条目");
        knowledgeLogMapper.insert(log);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeKnowledge(Long id) {
        // 判断主记录是否存在
        Knowledge entity = adminKnowledgeMapper.selectById(id);
        if(entity == null){
            throw new RuntimeException("该知识库数据不存在");
        }
        Long userId = CurrentUserUtil.getUserId();

        // 删除关联相似问法子表 sys_knowledge_question (kb_id)
        LambdaQueryWrapper<SimilarQuestion> simWrapper = new LambdaQueryWrapper<>();
        simWrapper.eq(SimilarQuestion::getKbId, id);
        similarQuestionMapper.delete(simWrapper);

        // 删除主知识库
        adminKnowledgeMapper.deleteById(id);

        // 写入删除操作日志
        KnowledgeLog delLog = new KnowledgeLog();
        delLog.setKnowledgeId(id);
        delLog.setOperateType("DELETE");
        delLog.setOperatorId(userId);
        delLog.setOperateContent("删除知识库条目");
        knowledgeLogMapper.insert(delLog);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void batchRemoveKnowledge(List<Long> idList) {
        if(idList == null || idList.isEmpty()){
            throw new RuntimeException("待删除id集合不能为空");
        }
        Long userId = CurrentUserUtil.getUserId();

        //级联删除相似问法
        LambdaQueryWrapper<SimilarQuestion> simWrapper = new LambdaQueryWrapper<>();
        simWrapper.in(SimilarQuestion::getKbId, idList);
        similarQuestionMapper.delete(simWrapper);

        //删除主表
        adminKnowledgeMapper.deleteBatchIds(idList);

        //循环写入多条删除日志（每一条知识库生成一条日志）
        for (Long kbId : idList) {
            KnowledgeLog delLog = new KnowledgeLog();
            delLog.setKnowledgeId(kbId);
            delLog.setOperateType("DELETE");
            delLog.setOperatorId(userId);
            delLog.setOperateContent("批量删除知识库条目");
            knowledgeLogMapper.insert(delLog);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changeStatus(Long id, Integer status) {
        Knowledge old = adminKnowledgeMapper.selectById(id);
        if(old == null){
            throw new RuntimeException("知识库记录不存在");
        }
        // 更新主表状态
        Knowledge updateEntity = new Knowledge();
        updateEntity.setId(id);
        updateEntity.setStatus(status);
        updateEntity.setUpdateBy(CurrentUserUtil.getUserId());
        adminKnowledgeMapper.updateById(updateEntity);

        // 业务说明：只改主表状态；子表状态不动；RAG检索的时候过滤status=0的数据即可
        // 不需要修改相似问法status；检索查询条件同时判断主知识库status

        // 写操作日志
        KnowledgeLog log = new KnowledgeLog();
        log.setKnowledgeId(id);
        log.setOperateType("EDIT");
        log.setOperatorId(CurrentUserUtil.getUserId());
        if(status == 1){
            log.setOperateContent("启用知识库条目");
        }else{
            log.setOperateContent("禁用知识库条目");
        }
        knowledgeLogMapper.insert(log);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void reEmbed(Long id) {
        Knowledge mainKb = adminKnowledgeMapper.selectById(id);
        if(mainKb == null){
            throw new RuntimeException("知识库记录不存在");
        }
        Long userId = CurrentUserUtil.getUserId();

        // --------1、主知识库重新向量化--------
        float[] mainEmbedding = embeddingService.getEmbedding(mainKb.getQuestion());
        Knowledge updateMain = new Knowledge();
        updateMain.setId(id);
        List<Double> doubleList = new ArrayList<>();
        for (float v : mainEmbedding) {
            doubleList.add((double) v);
        }
        updateMain.setEmbedding(doubleList);
        updateMain.setEmbedStatus(1);
        updateMain.setUpdateBy(userId);
        adminKnowledgeMapper.updateById(updateMain);

        // --------2、查询全部关联相似问法，逐个重新向量化--------
        LambdaQueryWrapper<SimilarQuestion> simWrapper = new LambdaQueryWrapper<>();
        simWrapper.eq(SimilarQuestion::getKbId, id);
        List<SimilarQuestion> simList = similarQuestionMapper.selectList(simWrapper);

        for (SimilarQuestion sim : simList) {
            float[] simEmbedding = embeddingService.getEmbedding(sim.getQuestion());
            SimilarQuestion updateSim = new SimilarQuestion();
            updateSim.setId(sim.getId());

            updateSim.setEmbedding(floatToDoubleArray(simEmbedding));
            updateSim.setEmbedStatus(1);
            similarQuestionMapper.updateById(updateSim);
        }

        // --------3、写入操作日志 operate_type = RE_EMBED --------
        KnowledgeLog log = new KnowledgeLog();
        log.setKnowledgeId(id);
        log.setOperateType("RE_EMBED");
        log.setOperatorId(userId);
        log.setOperateContent("手动重新向量化知识库及其相似问法");
        knowledgeLogMapper.insert(log);
    }


    /**
     * float数组转double数组
     */
    private double[] floatToDoubleArray(float[] floats){
        double[] res = new double[floats.length];
        for(int i=0;i<floats.length;i++){
            res[i]=floats[i];
        }
        return res;
    }
}
