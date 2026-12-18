# file_id=6 method_idx=37236 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;-><clinit>()V"
.method static constructor <clinit>()V
    .registers 3

    new-instance v0, Landroid/util/LruCache;
    const/16 v1, 0x320
    invoke-direct {v0, v1}, Landroid/util/LruCache;-><init>(I)V
    sput-object v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->K:Landroid/util/LruCache;
    new-instance v0, Landroid/os/HandlerThread;
    const-string v1, "PreMeasuredThread"
    const/4 v2, -0x8
    invoke-direct {v0, v1, v2}, Landroid/os/HandlerThread;-><init>(Ljava/lang/String;I)V
    invoke-virtual {v0}, Ljava/lang/Thread;->start()V
    invoke-virtual {v0}, Landroid/os/HandlerThread;->getLooper()Landroid/os/Looper;
    move-result-object v0
    if-eqz v0, :label_0021
    new-instance v1, Landroid/os/Handler;
    invoke-direct {v1, v0}, Landroid/os/Handler;-><init>(Landroid/os/Looper;)V
    sput-object v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->L:Landroid/os/Handler;
    :label_0021
    return-void
.end method

# file_id=6 method_idx=37237 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;-><init>(Landroid/content/Context;)V"
.method public constructor <init>(Landroid/content/Context;)V
    .registers 6

    invoke-direct {v4, v5}, Landroid/view/View;-><init>(Landroid/content/Context;)V
    new-instance v0, Lcom/tencent/neattextview/textview/view/e;
    const/4 v1, 0x0
    invoke-direct {v0, v4, v1}, Lcom/tencent/neattextview/textview/view/e;-><init>(Lcom/tencent/neattextview/textview/view/NeatTextView;Lcom/tencent/neattextview/textview/view/b;)V
    iput-object v0, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->g:Lcom/tencent/neattextview/textview/view/e;
    const v0, 0x7fffffff
    iput v0, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->q:I
    iput v0, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->r:I
    iput v0, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->s:I
    const/4 v0, 0x0
    iput v0, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->t:I
    iput v0, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->u:I
    const/4 v2, 0x0
    iput v2, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->v:F
    const/high16 v2, 0x3f800000
    iput v2, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->w:F
    const-string v2, ""
    iput-object v2, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->x:Ljava/lang/CharSequence;
    sget-object v2, Landroid/widget/TextView$BufferType;->NORMAL:Landroid/widget/TextView$BufferType;
    invoke-static {}, Landroid/text/Spannable$Factory;->getInstance()Landroid/text/Spannable$Factory;
    move-result-object v2
    iput-object v2, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->y:Landroid/text/Spannable$Factory;
    const/4 v2, 0x1
    iput-boolean v2, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->B:Z
    const v3, 0x800033
    iput v3, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->D:I
    iput-boolean v2, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->G:Z
    invoke-virtual {v4, v5, v1, v0}, Lcom/tencent/neattextview/textview/view/NeatTextView;->g(Landroid/content/Context;Landroid/util/AttributeSet;I)V
    return-void
.end method

# file_id=6 method_idx=37238 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V"
.method public constructor <init>(Landroid/content/Context;Landroid/util/AttributeSet;)V
    .registers 6

    invoke-direct {v3, v4, v5}, Landroid/view/View;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V
    new-instance v0, Lcom/tencent/neattextview/textview/view/e;
    const/4 v1, 0x0
    invoke-direct {v0, v3, v1}, Lcom/tencent/neattextview/textview/view/e;-><init>(Lcom/tencent/neattextview/textview/view/NeatTextView;Lcom/tencent/neattextview/textview/view/b;)V
    iput-object v0, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->g:Lcom/tencent/neattextview/textview/view/e;
    const v0, 0x7fffffff
    iput v0, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->q:I
    iput v0, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->r:I
    iput v0, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->s:I
    const/4 v0, 0x0
    iput v0, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->t:I
    iput v0, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->u:I
    const/4 v1, 0x0
    iput v1, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->v:F
    const/high16 v1, 0x3f800000
    iput v1, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->w:F
    const-string v1, ""
    iput-object v1, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->x:Ljava/lang/CharSequence;
    sget-object v1, Landroid/widget/TextView$BufferType;->NORMAL:Landroid/widget/TextView$BufferType;
    invoke-static {}, Landroid/text/Spannable$Factory;->getInstance()Landroid/text/Spannable$Factory;
    move-result-object v1
    iput-object v1, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->y:Landroid/text/Spannable$Factory;
    const/4 v1, 0x1
    iput-boolean v1, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->B:Z
    const v2, 0x800033
    iput v2, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->D:I
    iput-boolean v1, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->G:Z
    invoke-virtual {v3, v4, v5, v0}, Lcom/tencent/neattextview/textview/view/NeatTextView;->g(Landroid/content/Context;Landroid/util/AttributeSet;I)V
    return-void
.end method

# file_id=6 method_idx=37239 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V"
.method public constructor <init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V
    .registers 6

    invoke-direct {v2, v3, v4, v5}, Landroid/view/View;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V
    new-instance v0, Lcom/tencent/neattextview/textview/view/e;
    const/4 v1, 0x0
    invoke-direct {v0, v2, v1}, Lcom/tencent/neattextview/textview/view/e;-><init>(Lcom/tencent/neattextview/textview/view/NeatTextView;Lcom/tencent/neattextview/textview/view/b;)V
    iput-object v0, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->g:Lcom/tencent/neattextview/textview/view/e;
    const v0, 0x7fffffff
    iput v0, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->q:I
    iput v0, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->r:I
    iput v0, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->s:I
    const/4 v0, 0x0
    iput v0, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->t:I
    iput v0, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->u:I
    const/4 v0, 0x0
    iput v0, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->v:F
    const/high16 v0, 0x3f800000
    iput v0, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->w:F
    const-string v0, ""
    iput-object v0, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->x:Ljava/lang/CharSequence;
    sget-object v0, Landroid/widget/TextView$BufferType;->NORMAL:Landroid/widget/TextView$BufferType;
    invoke-static {}, Landroid/text/Spannable$Factory;->getInstance()Landroid/text/Spannable$Factory;
    move-result-object v0
    iput-object v0, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->y:Landroid/text/Spannable$Factory;
    const/4 v0, 0x1
    iput-boolean v0, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->B:Z
    const v1, 0x800033
    iput v1, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->D:I
    iput-boolean v0, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->G:Z
    invoke-virtual {v2, v3, v4, v5}, Lcom/tencent/neattextview/textview/view/NeatTextView;->g(Landroid/content/Context;Landroid/util/AttributeSet;I)V
    return-void
.end method

# file_id=6 method_idx=37240 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->a()Ljava/lang/CharSequence;"
.method public a()Ljava/lang/CharSequence;
    .registers 2

    iget-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->x:Ljava/lang/CharSequence;
    if-nez v0, :label_0006
    const-string v0, ""
    :label_0006
    return-object v0
.end method

# file_id=6 method_idx=37241 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->b(Ljava/lang/CharSequence;)V"
.method public b(Ljava/lang/CharSequence;)V
    .registers 4

    sget-object v0, Landroid/widget/TextView$BufferType;->NORMAL:Landroid/widget/TextView$BufferType;
    const/4 v1, 0x0
    invoke-virtual {v2, v3, v0, v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->c(Ljava/lang/CharSequence;Landroid/widget/TextView$BufferType;Ljava/lang/Boolean;)V
    return-void
.end method

# file_id=6 method_idx=37242 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->c(Ljava/lang/CharSequence;Landroid/widget/TextView$BufferType;Ljava/lang/Boolean;)V"
.method public c(Ljava/lang/CharSequence;Landroid/widget/TextView$BufferType;Ljava/lang/Boolean;)V
    .registers 10

    if-nez v7, :label_0004
    const-string v7, ""
    :label_0004
    sget-object v0, Landroid/widget/TextView$BufferType;->NORMAL:Landroid/widget/TextView$BufferType;
    if-ne v8, v0, :label_000d
    invoke-static {v7}, Landroid/text/TextUtils;->stringOrSpannedString(Ljava/lang/CharSequence;)Ljava/lang/CharSequence;
    move-result-object v7
    goto :label_0017
    :label_000d
    sget-object v0, Landroid/widget/TextView$BufferType;->SPANNABLE:Landroid/widget/TextView$BufferType;
    if-ne v8, v0, :label_0017
    iget-object v0, v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->y:Landroid/text/Spannable$Factory;
    invoke-virtual {v0, v7}, Landroid/text/Spannable$Factory;->newSpannable(Ljava/lang/CharSequence;)Landroid/text/Spannable;
    move-result-object v7
    :label_0017
    iput-object v7, v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->x:Ljava/lang/CharSequence;
    invoke-virtual {v6}, Lcom/tencent/neattextview/textview/view/NeatTextView;->h()Z
    move-result v0
    const/4 v1, 0x0
    const/4 v2, 0x1
    if-eqz v0, :label_0056
    if-eqz v9, :label_0028
    invoke-virtual {v9}, Ljava/lang/Boolean;->booleanValue()Z
    move-result v9
    goto :label_0052
    :label_0028
    invoke-interface {v7}, Ljava/lang/CharSequence;->toString()Ljava/lang/String;
    move-result-object v9
    sget-object v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->K:Landroid/util/LruCache;
    invoke-virtual {v6, v9}, Lcom/tencent/neattextview/textview/view/NeatTextView;->f(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v3
    invoke-virtual {v0, v3}, Landroid/util/LruCache;->get(Ljava/lang/Object;)Ljava/lang/Object;
    move-result-object v3
    check-cast v3, Lcom/tencent/neattextview/textview/view/h;
    if-nez v3, :label_0050
    const-string v3, "^[\\u0001-\\u00b7\\u4E00-\\u9FA5\\ue001-\\ue537\\u2005-\\u2027\\u3001-\\u3011\\uff01-\\uffe5\\u2100-\\u2900[\\ud83c\\udc00-\\ud83c\\udfff]|[\\ud83d\\udc00-\\ud83d\\udfff]]+$"
    invoke-virtual {v9, v3}, Ljava/lang/String;->matches(Ljava/lang/String;)Z
    move-result v3
    xor-int/2addr v3, v2
    invoke-virtual {v6, v9}, Lcom/tencent/neattextview/textview/view/NeatTextView;->f(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v9
    new-instance v4, Lcom/tencent/neattextview/textview/view/h;
    const/4 v5, 0x0
    invoke-direct {v4, v3, v5}, Lcom/tencent/neattextview/textview/view/h;-><init>(Z[F)V
    invoke-virtual {v0, v9, v4}, Landroid/util/LruCache;->put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
    move v9, v3
    goto :label_0052
    :label_0050
    iget-boolean v9, v3, Lcom/tencent/neattextview/textview/view/h;->a:Z
    :label_0052
    if-eqz v9, :label_0055
    goto :label_0056
    :label_0055
    move v2, v1
    :label_0056
    iput-boolean v2, v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->e:Z
    if-eqz v2, :label_0083
    invoke-virtual {v6}, Landroid/view/View;->getLayoutParams()Landroid/view/ViewGroup$LayoutParams;
    move-result-object v9
    if-eqz v9, :label_006b
    invoke-virtual {v6}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v9
    invoke-virtual {v6}, Landroid/view/View;->getLayoutParams()Landroid/view/ViewGroup$LayoutParams;
    move-result-object v0
    invoke-virtual {v9, v0}, Landroid/view/View;->setLayoutParams(Landroid/view/ViewGroup$LayoutParams;)V
    :label_006b
    invoke-virtual {v6}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v9
    invoke-virtual {v9, v7, v8}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;Landroid/widget/TextView$BufferType;)V
    invoke-virtual {v6}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v8
    invoke-virtual {v8}, Landroid/widget/TextView;->getText()Ljava/lang/CharSequence;
    move-result-object v8
    iput-object v8, v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->x:Ljava/lang/CharSequence;
    invoke-virtual {v6}, Landroid/view/View;->requestLayout()V
    invoke-virtual {v6}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    goto :label_0086
    :label_0083
    invoke-virtual {v6}, Lcom/tencent/neattextview/textview/view/NeatTextView;->e()V
    :label_0086
    iget-object v8, v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->x:Ljava/lang/CharSequence;
    instance-of v9, v8, Landroid/text/Spannable;
    if-eqz v9, :label_0099
    check-cast v8, Landroid/text/Spannable;
    invoke-interface {v7}, Ljava/lang/CharSequence;->length()I
    move-result v7
    const/16 v9, 0x12
    iget-object v0, v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->g:Lcom/tencent/neattextview/textview/view/e;
    invoke-interface {v8, v0, v1, v7, v9}, Landroid/text/Spannable;->setSpan(Ljava/lang/Object;III)V
    :label_0099
    return-void
.end method

# file_id=6 method_idx=37243 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->d(Lcom/tencent/neattextview/textview/view/NeatTextView;)Landroid/text/Layout;"
.method public static synthetic d(Lcom/tencent/neattextview/textview/view/NeatTextView;)Landroid/text/Layout;
    .registers 1

    invoke-direct {v0}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTxtLayout()Landroid/text/Layout;
    move-result-object v0
    return-object v0
.end method

# file_id=6 method_idx=37244 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->e()V"
.method public final e()V
    .registers 5

    const/4 v0, 0x0
    iput-object v0, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    sget-object v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->L:Landroid/os/Handler;
    if-eqz v0, :label_0034
    iget-object v1, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->x:Ljava/lang/CharSequence;
    if-nez v1, :label_0020
    iget-object v2, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->z:Ljava/lang/CharSequence;
    if-eqz v2, :label_0020
    new-instance v1, Lcom/tencent/neattextview/textview/view/g;
    invoke-interface {v2}, Ljava/lang/CharSequence;->toString()Ljava/lang/String;
    move-result-object v2
    iget-object v3, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->h:Landroid/text/TextPaint;
    invoke-direct {v1, v2, v3}, Lcom/tencent/neattextview/textview/view/g;-><init>(Ljava/lang/String;Landroid/text/TextPaint;)V
    iput-object v1, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->H:Lcom/tencent/neattextview/textview/view/g;
    invoke-virtual {v0, v1}, Landroid/os/Handler;->post(Ljava/lang/Runnable;)Z
    goto :label_0034
    :label_0020
    if-eqz v1, :label_0033
    new-instance v2, Lcom/tencent/neattextview/textview/view/g;
    invoke-interface {v1}, Ljava/lang/CharSequence;->toString()Ljava/lang/String;
    move-result-object v1
    iget-object v3, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->h:Landroid/text/TextPaint;
    invoke-direct {v2, v1, v3}, Lcom/tencent/neattextview/textview/view/g;-><init>(Ljava/lang/String;Landroid/text/TextPaint;)V
    iput-object v2, v4, Lcom/tencent/neattextview/textview/view/NeatTextView;->H:Lcom/tencent/neattextview/textview/view/g;
    invoke-virtual {v0, v2}, Landroid/os/Handler;->post(Ljava/lang/Runnable;)Z
    goto :label_0034
    :label_0033
    return-void
    :label_0034
    invoke-virtual {v4}, Landroid/view/View;->requestLayout()V
    invoke-virtual {v4}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    return-void
.end method

# file_id=6 method_idx=37245 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->f(Ljava/lang/String;)Ljava/lang/String;"
.method public final f(Ljava/lang/String;)Ljava/lang/String;
    .registers 3

    new-instance v0, Ljava/lang/StringBuilder;
    invoke-direct {v0}, Ljava/lang/StringBuilder;-><init>()V
    invoke-virtual {v0, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    const-string v2, "#"
    invoke-virtual {v0, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    iget-object v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->h:Landroid/text/TextPaint;
    invoke-virtual {v2}, Landroid/graphics/Paint;->getTextSize()F
    move-result v2
    invoke-virtual {v0, v2}, Ljava/lang/StringBuilder;->append(F)Ljava/lang/StringBuilder;
    invoke-virtual {v0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v2
    return-object v2
.end method

# file_id=6 method_idx=37246 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->g(Landroid/content/Context;Landroid/util/AttributeSet;I)V"
.method public final g(Landroid/content/Context;Landroid/util/AttributeSet;I)V
    .registers 21

    move-object/from16 v1, v17
    move-object/from16 v0, v18
    new-instance v2, Lcom/tencent/neattextview/textview/view/i;
    invoke-virtual/range {v17 .. v17}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v3
    new-instance v4, Landroid/os/Handler;
    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;
    move-result-object v5
    invoke-direct {v4, v5}, Landroid/os/Handler;-><init>(Landroid/os/Looper;)V
    invoke-direct {v2, v3, v1, v4}, Lcom/tencent/neattextview/textview/view/i;-><init>(Landroid/content/Context;Lcom/tencent/neattextview/textview/view/a;Landroid/os/Handler;)V
    iput-object v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->A:Lcom/tencent/neattextview/textview/view/i;
    new-instance v2, Lcom/tencent/neattextview/textview/view/NeatTextView$AdaptedTextView;
    invoke-direct {v2, v0}, Lcom/tencent/neattextview/textview/view/NeatTextView$AdaptedTextView;-><init>(Landroid/content/Context;)V
    const/4 v3, 0x1
    invoke-virtual {v2, v3}, Landroid/view/View;->setClickable(Z)V
    invoke-virtual {v2, v3}, Landroid/view/View;->setFocusable(Z)V
    new-instance v4, Lcom/tencent/neattextview/textview/view/b;
    invoke-direct {v4, v1}, Lcom/tencent/neattextview/textview/view/b;-><init>(Lcom/tencent/neattextview/textview/view/NeatTextView;)V
    iput-object v4, v2, Lcom/tencent/neattextview/textview/view/NeatTextView$AdaptedTextView;->g:Lcom/tencent/neattextview/textview/view/d;
    iput-object v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->f:Landroid/widget/TextView;
    invoke-virtual/range {v17 .. v17}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v2
    invoke-virtual {v2}, Landroid/widget/TextView;->getPaint()Landroid/text/TextPaint;
    move-result-object v2
    iput-object v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->h:Landroid/text/TextPaint;
    sget-object v2, Ly66/a;->a:[I
    const/4 v4, 0x0
    move-object/from16 v5, v19
    move/from16 v6, v20
    invoke-virtual {v0, v5, v2, v6, v4}, Landroid/content/Context;->obtainStyledAttributes(Landroid/util/AttributeSet;[III)Landroid/content/res/TypedArray;
    move-result-object v2
    :label_0042
    invoke-virtual {v2}, Landroid/content/res/TypedArray;->getIndexCount()I
    move-result v0
    const/high16 v7, -0x1000000
    const/4 v8, -0x1
    const/16 v9, 0xf
    const/4 v10, 0x0
    move v11, v4
    move v12, v7
    move/from16 v16, v8
    move v13, v9
    const v14, -0xffff01
    const v15, -0x777778
    :label_0057
    const/4 v5, 0x3
    if-ge v11, v0, :label_0170
    invoke-virtual {v2, v11}, Landroid/content/res/TypedArray;->getIndex(I)I
    move-result v6
    if-nez v6, :label_0069
    invoke-virtual {v2, v6, v9}, Landroid/content/res/TypedArray;->getDimensionPixelSize(II)I
    move-result v13
    :label_0064
    const v5, -0xffff01
    goto/16 :label_0169
    :label_0069
    if-ne v6, v5, :label_0070
    invoke-virtual {v2, v6, v7}, Landroid/content/res/TypedArray;->getColor(II)I
    move-result v12
    goto :label_0064
    :label_0070
    const/16 v5, 0x17
    if-ne v6, v5, :label_0082
    invoke-virtual {v2, v6, v4}, Landroid/content/res/TypedArray;->getBoolean(IZ)Z
    move-result v5
    if-eqz v5, :label_007c
    move v5, v3
    goto :label_007e
    :label_007c
    iget v5, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->q:I
    :label_007e
    invoke-virtual {v1, v5}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setMaxLines(I)V
    goto :label_0090
    :label_0082
    const v5, 0x7fffffff
    const/16 v4, 0x14
    if-ne v6, v4, :label_0097
    invoke-virtual {v2, v6, v5}, Landroid/content/res/TypedArray;->getInt(II)I
    move-result v4
    invoke-virtual {v1, v4}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setLines(I)V
    :label_0090
    move/from16 v7, v16
    const v5, -0xffff01
    goto/16 :label_0167
    :label_0097
    const/16 v4, 0x10
    const/4 v7, 0x7
    if-ne v6, v7, :label_00a4
    invoke-virtual {v2, v6, v4}, Landroid/content/res/TypedArray;->getInt(II)I
    move-result v4
    invoke-virtual {v1, v4}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setTextGravity(I)V
    goto :label_0090
    :label_00a4
    const/16 v7, 0xd
    if-ne v6, v7, :label_00b2
    iget v4, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->r:I
    invoke-virtual {v2, v6, v4}, Landroid/content/res/TypedArray;->getDimensionPixelSize(II)I
    move-result v4
    invoke-virtual {v1, v4}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setMaxWidth(I)V
    goto :label_0090
    :label_00b2
    const/16 v7, 0x18
    if-ne v6, v7, :label_00c1
    iget v4, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->v:F
    float-to-int v4, v4
    invoke-virtual {v2, v6, v4}, Landroid/content/res/TypedArray;->getDimensionPixelSize(II)I
    move-result v4
    invoke-virtual {v1, v4}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setSpacingAdd(I)V
    goto :label_0090
    :label_00c1
    const/16 v7, 0x19
    if-ne v6, v7, :label_00d0
    invoke-virtual {v2, v6, v3}, Landroid/content/res/TypedArray;->getDimensionPixelSize(II)I
    move-result v4
    int-to-float v4, v4
    iget v5, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->v:F
    invoke-virtual {v1, v4, v5}, Lcom/tencent/neattextview/textview/view/NeatTextView;->k(FF)V
    goto :label_0090
    :label_00d0
    if-ne v6, v9, :label_00dc
    iget v4, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->t:I
    invoke-virtual {v2, v6, v4}, Landroid/content/res/TypedArray;->getDimensionPixelSize(II)I
    move-result v4
    invoke-virtual {v1, v4}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setMinWidth(I)V
    goto :label_0090
    :label_00dc
    if-ne v6, v4, :label_00e8
    iget v4, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->u:I
    invoke-virtual {v2, v6, v4}, Landroid/content/res/TypedArray;->getDimensionPixelSize(II)I
    move-result v4
    invoke-virtual {v1, v4}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setMinHeight(I)V
    goto :label_0090
    :label_00e8
    const/16 v4, 0xe
    if-ne v6, v4, :label_00f6
    iget v4, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->s:I
    invoke-virtual {v2, v6, v4}, Landroid/content/res/TypedArray;->getDimensionPixelSize(II)I
    move-result v4
    invoke-virtual {v1, v4}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setMaxHeight(I)V
    goto :label_0090
    :label_00f6
    const/16 v4, 0x13
    if-ne v6, v4, :label_0102
    invoke-virtual {v2, v6, v5}, Landroid/content/res/TypedArray;->getInt(II)I
    move-result v4
    invoke-virtual {v1, v4}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setMaxLines(I)V
    goto :label_0090
    :label_0102
    const/16 v4, 0x11
    if-ne v6, v4, :label_010d
    invoke-virtual {v2, v6}, Landroid/content/res/TypedArray;->getString(I)Ljava/lang/String;
    move-result-object v4
    move-object v10, v4
    goto/16 :label_0064
    :label_010d
    const/16 v4, 0x16
    if-ne v6, v4, :label_011a
    invoke-virtual {v2, v6, v8}, Landroid/content/res/TypedArray;->getDimensionPixelSize(II)I
    move-result v4
    invoke-virtual {v1, v4}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setWidth(I)V
    goto/16 :label_0090
    :label_011a
    const/16 v4, 0x15
    if-ne v6, v4, :label_0127
    invoke-virtual {v2, v6, v8}, Landroid/content/res/TypedArray;->getDimensionPixelSize(II)I
    move-result v4
    invoke-virtual {v1, v4}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setHeight(I)V
    goto/16 :label_0090
    :label_0127
    const/16 v4, 0x12
    if-ne v6, v4, :label_0134
    invoke-virtual {v2, v6}, Landroid/content/res/TypedArray;->getText(I)Ljava/lang/CharSequence;
    move-result-object v4
    invoke-virtual {v1, v4}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setHint(Ljava/lang/CharSequence;)V
    goto/16 :label_0090
    :label_0134
    const/4 v4, 0x4
    if-ne v6, v4, :label_0140
    const v4, -0x777778
    invoke-virtual {v2, v6, v4}, Landroid/content/res/TypedArray;->getColor(II)I
    move-result v15
    goto/16 :label_0064
    :label_0140
    const v4, -0x777778
    const/4 v5, 0x5
    if-ne v6, v5, :label_014e
    const v5, -0xffff01
    invoke-virtual {v2, v6, v5}, Landroid/content/res/TypedArray;->getColor(II)I
    move-result v14
    goto :label_0169
    :label_014e
    const v5, -0xffff01
    const/4 v7, 0x6
    if-ne v6, v7, :label_015b
    move/from16 v7, v16
    invoke-virtual {v2, v6, v7}, Landroid/content/res/TypedArray;->getInt(II)I
    move-result v16
    goto :label_0169
    :label_015b
    move/from16 v7, v16
    const/16 v4, 0x1b
    if-ne v6, v4, :label_0167
    invoke-virtual {v2, v6, v3}, Landroid/content/res/TypedArray;->getBoolean(IZ)Z
    move-result v4
    iput-boolean v4, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->G:Z
    :label_0167
    move/from16 v16, v7
    :label_0169
    add-int/lit8 v11, v11, 0x1
    const/4 v4, 0x0
    const/high16 v7, -0x1000000
    goto/16 :label_0057
    :label_0170
    move/from16 v7, v16
    invoke-virtual {v2}, Landroid/content/res/TypedArray;->recycle()V
    invoke-virtual {v1, v12}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setTextColor(I)V
    int-to-float v0, v13
    invoke-direct {v1, v0}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setRawTextSize(F)V
    invoke-virtual {v1, v14}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setLinkTextColor(I)V
    invoke-virtual {v1, v15}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setHintTextColor(I)V
    if-eq v7, v3, :label_0196
    const/4 v0, 0x2
    if-eq v7, v0, :label_0190
    if-eq v7, v5, :label_018a
    goto :label_019b
    :label_018a
    sget-object v0, Landroid/text/TextUtils$TruncateAt;->END:Landroid/text/TextUtils$TruncateAt;
    invoke-virtual {v1, v0}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setEllipsize(Landroid/text/TextUtils$TruncateAt;)V
    goto :label_019b
    :label_0190
    sget-object v0, Landroid/text/TextUtils$TruncateAt;->MIDDLE:Landroid/text/TextUtils$TruncateAt;
    invoke-virtual {v1, v0}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setEllipsize(Landroid/text/TextUtils$TruncateAt;)V
    goto :label_019b
    :label_0196
    sget-object v0, Landroid/text/TextUtils$TruncateAt;->START:Landroid/text/TextUtils$TruncateAt;
    invoke-virtual {v1, v0}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setEllipsize(Landroid/text/TextUtils$TruncateAt;)V
    :label_019b
    invoke-static {v10}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v0
    if-nez v0, :label_01a4
    invoke-virtual {v1, v10}, Lcom/tencent/neattextview/textview/view/NeatTextView;->b(Ljava/lang/CharSequence;)V
    :label_01a4
    invoke-virtual/range {v17 .. v17}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    invoke-virtual/range {v17 .. v17}, Landroid/view/View;->getPaddingLeft()I
    move-result v2
    invoke-virtual/range {v17 .. v17}, Landroid/view/View;->getPaddingTop()I
    move-result v3
    invoke-virtual/range {v17 .. v17}, Landroid/view/View;->getPaddingRight()I
    move-result v4
    invoke-virtual/range {v17 .. v17}, Landroid/view/View;->getPaddingBottom()I
    move-result v5
    invoke-virtual {v0, v2, v3, v4, v5}, Landroid/widget/TextView;->setPadding(IIII)V
    return-void
    :label_01bc
    move-exception v0
    invoke-virtual {v2}, Landroid/content/res/TypedArray;->recycle()V
    throw v0
    .catchall {:label_0042 .. :label_0167} :label_01bc
.end method

# file_id=6 method_idx=37247 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getCurrentHintTextColor()I"
.method public final getCurrentHintTextColor()I
    .registers 2

    iget-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->m:Landroid/content/res/ColorStateList;
    if-eqz v0, :label_0007
    iget v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->p:I
    goto :label_0009
    :label_0007
    iget v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->o:I
    :label_0009
    return v0
.end method

# file_id=6 method_idx=37248 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getCurrentTextColor()I"
.method public final getCurrentTextColor()I
    .registers 2

    iget v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->o:I
    return v0
.end method

# file_id=6 method_idx=37249 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getExtraEllipsizeWidth()F"
.method public getExtraEllipsizeWidth()F
    .registers 2

    iget v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->F:F
    return v0
.end method

# file_id=6 method_idx=37250 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getHint()Ljava/lang/CharSequence;"
.method public getHint()Ljava/lang/CharSequence;
    .registers 2

    iget-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->z:Ljava/lang/CharSequence;
    return-object v0
.end method

# file_id=6 method_idx=37251 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getHorizontalOffset()F"
.method public getHorizontalOffset()F
    .registers 4

    iget v0, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->D:I
    and-int/lit8 v0, v0, 0x7
    const/4 v1, 0x3
    if-eq v0, v1, :label_001e
    iget-object v0, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    if-eqz v0, :label_001e
    invoke-virtual {v3}, Landroid/view/View;->getMeasuredWidth()I
    move-result v0
    int-to-float v0, v0
    iget-object v1, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    invoke-virtual {v1}, Lb76/c;->s()[F
    move-result-object v1
    const/4 v2, 0x0
    aget v1, v1, v2
    sub-float/2addr v0, v1
    const/high16 v1, 0x40000000
    div-float/2addr v0, v1
    return v0
    :label_001e
    invoke-virtual {v3}, Landroid/view/View;->getPaddingLeft()I
    move-result v0
    int-to-float v0, v0
    return v0
.end method

# file_id=6 method_idx=37252 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getLayout()Lb76/a;"
.method public getLayout()Lb76/a;
    .registers 2

    iget-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->J:Lb76/a;
    if-eqz v0, :label_0005
    return-object v0
    :label_0005
    new-instance v0, Lcom/tencent/neattextview/textview/view/c;
    invoke-direct {v0, v1}, Lcom/tencent/neattextview/textview/view/c;-><init>(Lcom/tencent/neattextview/textview/view/NeatTextView;)V
    iput-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->J:Lb76/a;
    return-object v0
.end method

# file_id=6 method_idx=37253 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getLineCount()I"
.method public getLineCount()I
    .registers 2

    iget-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    if-eqz v0, :label_000b
    iget-object v0, v0, Lb76/c;->j:Ljava/util/ArrayList;
    invoke-virtual {v0}, Ljava/util/ArrayList;->size()I
    move-result v0
    goto :label_000c
    :label_000b
    const/4 v0, 0x0
    :label_000c
    return v0
.end method

# file_id=6 method_idx=37254 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getLineHeight()I"
.method public getLineHeight()I
    .registers 3

    iget-object v0, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->h:Landroid/text/TextPaint;
    const/4 v1, 0x0
    invoke-virtual {v0, v1}, Landroid/graphics/Paint;->getFontMetricsInt(Landroid/graphics/Paint$FontMetricsInt;)I
    move-result v0
    int-to-float v0, v0
    iget v1, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->w:F
    mul-float/2addr v0, v1
    iget v1, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->v:F
    add-float/2addr v0, v1
    invoke-static {v0}, Ljava/lang/Math;->round(F)I
    move-result v0
    return v0
.end method

# file_id=6 method_idx=37255 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getLineSpacingExtra()F"
.method public getLineSpacingExtra()F
    .registers 2

    iget v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->v:F
    return v0
.end method

# file_id=6 method_idx=37256 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getLineSpacingMultiplier()F"
.method public getLineSpacingMultiplier()F
    .registers 2

    iget v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->w:F
    return v0
.end method

# file_id=6 method_idx=37257 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getMaxHeight()I"
.method public getMaxHeight()I
    .registers 2

    iget v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->s:I
    return v0
.end method

# file_id=6 method_idx=37258 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getMaxLines()I"
.method public getMaxLines()I
    .registers 2

    iget v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->q:I
    return v0
.end method

# file_id=6 method_idx=37259 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getMaxWidth()I"
.method public getMaxWidth()I
    .registers 2

    iget v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->r:I
    return v0
.end method

# file_id=6 method_idx=37260 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getOnDoubleClickListener()Lcom/tencent/neattextview/textview/view/f;"
.method public getOnDoubleClickListener()Lcom/tencent/neattextview/textview/view/f;
    .registers 2

    iget-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->C:Lcom/tencent/neattextview/textview/view/f;
    return-object v0
.end method

# file_id=6 method_idx=37261 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getPaint()Landroid/text/TextPaint;"
.method public getPaint()Landroid/text/TextPaint;
    .registers 2

    iget-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->h:Landroid/text/TextPaint;
    return-object v0
.end method

# file_id=6 method_idx=37262 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getTextGravity()I"
.method public getTextGravity()I
    .registers 2

    iget v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->D:I
    return v0
.end method

# file_id=6 method_idx=37263 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getTextSize()F"
.method public getTextSize()F
    .registers 2

    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getPaint()Landroid/text/TextPaint;
    move-result-object v0
    invoke-virtual {v0}, Landroid/graphics/Paint;->getTextSize()F
    move-result v0
    return v0
.end method

# file_id=6 method_idx=37264 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getVerticalOffset()F"
.method public getVerticalOffset()F
    .registers 4

    iget v0, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->D:I
    and-int/lit8 v0, v0, 0x70
    const/16 v1, 0x30
    if-eq v0, v1, :label_001f
    iget-object v0, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    if-eqz v0, :label_001f
    invoke-virtual {v3}, Landroid/view/View;->getMeasuredHeight()I
    move-result v0
    int-to-float v0, v0
    iget-object v1, v3, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    invoke-virtual {v1}, Lb76/c;->s()[F
    move-result-object v1
    const/4 v2, 0x1
    aget v1, v1, v2
    sub-float/2addr v0, v1
    const/high16 v1, 0x40000000
    div-float/2addr v0, v1
    return v0
    :label_001f
    invoke-virtual {v3}, Landroid/view/View;->getPaddingTop()I
    move-result v0
    int-to-float v0, v0
    return v0
.end method

# file_id=6 method_idx=37265 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;"
.method public getWrappedTextView()Landroid/widget/TextView;
    .registers 2

    iget-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->f:Landroid/widget/TextView;
    return-object v0
.end method

# file_id=6 method_idx=37266 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTxtLayout()Landroid/text/Layout;"
.method private getWrappedTxtLayout()Landroid/text/Layout;
    .registers 2

    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    if-eqz v0, :label_000b
    invoke-virtual {v0}, Landroid/widget/TextView;->getLayout()Landroid/text/Layout;
    move-result-object v0
    return-object v0
    :label_000b
    const/4 v0, 0x0
    return-object v0
.end method

# file_id=6 method_idx=37267 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->h()Z"
.method public h()Z
    .registers 2

    iget-boolean v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->B:Z
    return v0
.end method

# file_id=6 method_idx=37268 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->i(II)Lb76/a;"
.method public i(II)Lb76/a;
    .registers 18

    move-object v0, v15
    iget-object v1, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->x:Ljava/lang/CharSequence;
    invoke-static {v1}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v1
    const/4 v2, 0x0
    if-nez v1, :label_0039
    new-instance v1, Lcom/tencent/neattextview/textview/layout/NeatLayout;
    iget-object v3, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->x:Ljava/lang/CharSequence;
    invoke-direct {v1, v3, v2}, Lcom/tencent/neattextview/textview/layout/NeatLayout;-><init>(Ljava/lang/CharSequence;[F)V
    invoke-virtual {v15}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getPaint()Landroid/text/TextPaint;
    move-result-object v4
    move/from16 v2, v16
    int-to-float v5, v2
    move/from16 v2, v17
    int-to-float v6, v2
    invoke-virtual {v15}, Landroid/view/View;->getPaddingLeft()I
    move-result v2
    int-to-float v7, v2
    invoke-virtual {v15}, Landroid/view/View;->getPaddingTop()I
    move-result v2
    int-to-float v8, v2
    invoke-virtual {v15}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getLineHeight()I
    move-result v2
    int-to-float v9, v2
    iget v10, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->q:I
    iget-object v11, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->E:Landroid/text/TextUtils$TruncateAt;
    iget v12, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->F:F
    iget-boolean v13, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->G:Z
    iget v14, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->D:I
    move-object v3, v1
    invoke-virtual/range {v3 .. v14}, Lb76/c;->r(Landroid/text/TextPaint;FFFFFILandroid/text/TextUtils$TruncateAt;FZI)V
    move-object v2, v1
    :label_0039
    return-object v2
.end method

# file_id=6 method_idx=37269 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V"
.method public invalidate()V
    .registers 1

    invoke-super {v0}, Landroid/view/View;->invalidate()V
    return-void
.end method

# file_id=6 method_idx=37270 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->j(Landroid/text/TextUtils$TruncateAt;F)V"
.method public j(Landroid/text/TextUtils$TruncateAt;F)V
    .registers 3

    iput v2, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->F:F
    iput-object v1, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->E:Landroid/text/TextUtils$TruncateAt;
    invoke-virtual {v0}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v1
    iget-object v2, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->E:Landroid/text/TextUtils$TruncateAt;
    invoke-virtual {v1, v2}, Landroid/widget/TextView;->setEllipsize(Landroid/text/TextUtils$TruncateAt;)V
    iget-object v1, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    if-eqz v1, :label_001a
    const/4 v1, 0x0
    iput-object v1, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    invoke-virtual {v0}, Landroid/view/View;->requestLayout()V
    invoke-virtual {v0}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    :label_001a
    return-void
.end method

# file_id=6 method_idx=37271 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->k(FF)V"
.method public k(FF)V
    .registers 4

    iput v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->v:F
    iput v3, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->w:F
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    invoke-virtual {v0, v2, v3}, Landroid/widget/TextView;->setLineSpacing(FF)V
    invoke-virtual {v1}, Landroid/view/View;->requestLayout()V
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    return-void
.end method

# file_id=6 method_idx=37272 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->l(IF)V"
.method public l(IF)V
    .registers 4

    invoke-virtual {v1}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v0
    if-nez v0, :label_000b
    invoke-static {}, Landroid/content/res/Resources;->getSystem()Landroid/content/res/Resources;
    move-result-object v0
    goto :label_000f
    :label_000b
    invoke-virtual {v0}, Landroid/content/Context;->getResources()Landroid/content/res/Resources;
    move-result-object v0
    :label_000f
    invoke-virtual {v0}, Landroid/content/res/Resources;->getDisplayMetrics()Landroid/util/DisplayMetrics;
    move-result-object v0
    invoke-static {v2, v3, v0}, Landroid/util/TypedValue;->applyDimension(IFLandroid/util/DisplayMetrics;)F
    move-result v2
    invoke-direct {v1, v2}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setRawTextSize(F)V
    return-void
.end method

# file_id=6 method_idx=37273 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->m()V"
.method public final m()V
    .registers 7

    iget-object v0, v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->i:Landroid/content/res/ColorStateList;
    invoke-virtual {v6}, Landroid/view/View;->getDrawableState()[I
    move-result-object v1
    const/4 v2, 0x0
    invoke-virtual {v0, v1, v2}, Landroid/content/res/ColorStateList;->getColorForState([II)I
    move-result v0
    iget v1, v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->o:I
    const/4 v3, 0x1
    if-eq v0, v1, :label_0014
    iput v0, v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->o:I
    move v0, v3
    goto :label_0015
    :label_0014
    move v0, v2
    :label_0015
    iget-object v1, v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->n:Landroid/content/res/ColorStateList;
    if-eqz v1, :label_002a
    invoke-virtual {v6}, Landroid/view/View;->getDrawableState()[I
    move-result-object v4
    invoke-virtual {v1, v4, v2}, Landroid/content/res/ColorStateList;->getColorForState([II)I
    move-result v1
    iget-object v4, v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->h:Landroid/text/TextPaint;
    iget v5, v4, Landroid/text/TextPaint;->linkColor:I
    if-eq v1, v5, :label_002a
    iput v1, v4, Landroid/text/TextPaint;->linkColor:I
    move v0, v3
    :label_002a
    iget-object v1, v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->m:Landroid/content/res/ColorStateList;
    if-eqz v1, :label_0047
    invoke-virtual {v6}, Landroid/view/View;->getDrawableState()[I
    move-result-object v4
    invoke-virtual {v1, v4, v2}, Landroid/content/res/ColorStateList;->getColorForState([II)I
    move-result v1
    iget v2, v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->p:I
    if-eq v1, v2, :label_0047
    iput v1, v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->p:I
    iget-object v1, v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->x:Ljava/lang/CharSequence;
    if-eqz v1, :label_0048
    invoke-interface {v1}, Ljava/lang/CharSequence;->length()I
    move-result v1
    if-nez v1, :label_0047
    goto :label_0048
    :label_0047
    move v3, v0
    :label_0048
    if-eqz v3, :label_004d
    invoke-virtual {v6}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    :label_004d
    return-void
.end method

# file_id=6 method_idx=37274 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->onDraw(Landroid/graphics/Canvas;)V"
.method public onDraw(Landroid/graphics/Canvas;)V
    .registers 32

    move-object/from16 v0, v30
    move-object/from16 v13, v31
    invoke-super/range {v30 .. v31}, Landroid/view/View;->onDraw(Landroid/graphics/Canvas;)V
    iget v1, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->o:I
    iget-object v2, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->z:Ljava/lang/CharSequence;
    invoke-static {v2}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v2
    if-nez v2, :label_001f
    iget-object v2, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->x:Ljava/lang/CharSequence;
    invoke-static {v2}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v2
    if-eqz v2, :label_001f
    iget-object v2, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->m:Landroid/content/res/ColorStateList;
    if-eqz v2, :label_001f
    iget v1, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->p:I
    :label_001f
    iget-object v2, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->h:Landroid/text/TextPaint;
    invoke-virtual {v2, v1}, Landroid/graphics/Paint;->setColor(I)V
    iget-object v1, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->h:Landroid/text/TextPaint;
    invoke-virtual/range {v30 .. v30}, Landroid/view/View;->getDrawableState()[I
    move-result-object v2
    iput-object v2, v1, Landroid/text/TextPaint;->drawableState:[I
    iget-boolean v1, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->e:Z
    if-eqz v1, :label_0052
    invoke-virtual/range {v31 .. v31}, Landroid/graphics/Canvas;->save()I
    invoke-virtual/range {v30 .. v30}, Landroid/view/View;->getPaddingLeft()I
    move-result v1
    int-to-float v1, v1
    invoke-virtual/range {v30 .. v30}, Landroid/view/View;->getPaddingTop()I
    move-result v2
    int-to-float v2, v2
    invoke-virtual {v13, v1, v2}, Landroid/graphics/Canvas;->translate(FF)V
    invoke-virtual/range {v30 .. v30}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v1
    invoke-virtual {v1}, Landroid/widget/TextView;->getLayout()Landroid/text/Layout;
    move-result-object v1
    if-eqz v1, :label_004d
    invoke-virtual {v1, v13}, Landroid/text/Layout;->draw(Landroid/graphics/Canvas;)V
    :label_004d
    invoke-virtual/range {v31 .. v31}, Landroid/graphics/Canvas;->restore()V
    goto/16 :label_027d
    :label_0052
    iget-object v1, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    if-eqz v1, :label_027d
    iget-object v1, v1, Lb76/c;->d:Landroid/text/TextPaint;
    if-eqz v1, :label_005f
    iget-object v2, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->h:Landroid/text/TextPaint;
    invoke-virtual {v1, v2}, Landroid/text/TextPaint;->set(Landroid/text/TextPaint;)V
    :label_005f
    iget-object v14, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    invoke-virtual/range {v30 .. v30}, Landroid/view/View;->getPaddingLeft()I
    move-result v1
    int-to-float v1, v1
    invoke-virtual/range {v30 .. v30}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getVerticalOffset()F
    move-result v2
    invoke-virtual {v14}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    invoke-virtual/range {v31 .. v31}, Landroid/graphics/Canvas;->save()I
    invoke-virtual {v13, v1, v2}, Landroid/graphics/Canvas;->translate(FF)V
    iget-object v1, v14, Lb76/c;->k:Ljava/util/LinkedList;
    invoke-virtual {v1}, Ljava/util/AbstractCollection;->iterator()Ljava/util/Iterator;
    move-result-object v1
    :label_0079
    invoke-interface {v1}, Ljava/util/Iterator;->hasNext()Z
    move-result v2
    iget-object v3, v14, Lb76/c;->j:Ljava/util/ArrayList;
    if-eqz v2, :label_008d
    invoke-interface {v1}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v2
    check-cast v2, La76/b;
    iget-object v4, v14, Lb76/c;->d:Landroid/text/TextPaint;
    invoke-virtual {v2, v13, v4, v3}, La76/b;->b(Landroid/graphics/Canvas;Landroid/text/TextPaint;Ljava/util/List;)V
    goto :label_0079
    :label_008d
    invoke-virtual {v3}, Ljava/util/ArrayList;->iterator()Ljava/util/Iterator;
    move-result-object v15
    const/16 v16, 0x0
    move/from16 v17, v16
    :label_0095
    invoke-interface {v15}, Ljava/util/Iterator;->hasNext()Z
    move-result v1
    if-eqz v1, :label_027a
    invoke-interface {v15}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v1
    check-cast v1, Lb76/b;
    iget-object v12, v14, Lb76/c;->d:Landroid/text/TextPaint;
    move-object v11, v1
    check-cast v11, Lb76/d;
    invoke-virtual {v11}, Lb76/d;->a()F
    move-result v1
    add-float v18, v16, v1
    invoke-virtual {v12}, Landroid/graphics/Paint;->getFontMetrics()Landroid/graphics/Paint$FontMetrics;
    move-result-object v10
    iget v1, v10, Landroid/graphics/Paint$FontMetrics;->bottom:F
    iget v9, v11, Lb76/d;->o:F
    sub-float v1, v9, v1
    iget v2, v10, Landroid/graphics/Paint$FontMetrics;->top:F
    add-float/2addr v1, v2
    const/high16 v19, 0x40000000
    div-float v1, v1, v19
    add-float v1, v1, v17
    sub-float v8, v1, v2
    iget-object v7, v11, Lb76/d;->d:Lb76/c;
    iget-object v1, v7, Lb76/c;->C:Lb76/e;
    iget-object v2, v1, Lb76/e;->d:[I
    iget-object v3, v1, Lb76/e;->e:[I
    iget-object v1, v1, Lb76/e;->c:[Ljava/lang/Object;
    check-cast v1, [Landroid/text/style/LineBackgroundSpan;
    new-instance v4, Ljava/util/LinkedList;
    invoke-direct {v4}, Ljava/util/LinkedList;-><init>()V
    const/16 v20, 0x0
    move/from16 v5, v20
    :label_00d6
    iget-object v6, v7, Lb76/c;->C:Lb76/e;
    iget v6, v6, Lb76/e;->b:I
    iget v0, v11, Lb76/d;->f:I
    iget v13, v11, Lb76/d;->g:I
    if-ge v5, v6, :label_00f5
    aget v6, v2, v5
    if-ge v6, v13, :label_00ee
    aget v6, v3, v5
    if-gt v6, v0, :label_00e9
    goto :label_00ee
    :label_00e9
    aget-object v0, v1, v5
    invoke-virtual {v4, v0}, Ljava/util/LinkedList;->add(Ljava/lang/Object;)Z
    :label_00ee
    add-int/lit8 v5, v5, 0x1
    move-object/from16 v0, v30
    move-object/from16 v13, v31
    goto :label_00d6
    :label_00f5
    invoke-interface {v4}, Ljava/util/List;->iterator()Ljava/util/Iterator;
    move-result-object v21
    :label_00f9
    invoke-interface/range {v21 .. v21}, Ljava/util/Iterator;->hasNext()Z
    move-result v1
    if-eqz v1, :label_0150
    invoke-interface/range {v21 .. v21}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v1
    check-cast v1, Landroid/text/style/LineBackgroundSpan;
    iget-object v2, v11, Lb76/d;->t:Landroid/graphics/RectF;
    iget v3, v2, Landroid/graphics/RectF;->left:F
    float-to-int v4, v3
    iget v3, v2, Landroid/graphics/RectF;->right:F
    float-to-int v5, v3
    iget v3, v2, Landroid/graphics/RectF;->top:F
    float-to-int v6, v3
    float-to-int v3, v8
    iget v2, v2, Landroid/graphics/RectF;->bottom:F
    float-to-int v2, v2
    move/from16 v22, v0
    iget-object v0, v7, Lb76/c;->a:Ljava/lang/CharSequence;
    move-object/from16 v23, v10
    iget v10, v11, Lb76/d;->f:I
    move-object/from16 v24, v14
    iget v14, v11, Lb76/d;->g:I
    move-object/from16 v25, v15
    iget v15, v11, Lb76/d;->h:I
    move/from16 v26, v2
    move-object/from16 v2, v31
    move/from16 v27, v3
    move-object v3, v12
    move-object/from16 v28, v7
    move/from16 v7, v27
    move/from16 v27, v8
    move/from16 v8, v26
    move/from16 v26, v9
    move-object v9, v0
    move-object/from16 v0, v23
    move-object v0, v11
    move v11, v14
    move-object v14, v12
    move v12, v15
    invoke-interface/range {v1 .. v12}, Landroid/text/style/LineBackgroundSpan;->drawBackground(Landroid/graphics/Canvas;Landroid/graphics/Paint;IIIIILjava/lang/CharSequence;III)V
    move-object v11, v0
    move-object v12, v14
    move/from16 v0, v22
    move-object/from16 v10, v23
    move-object/from16 v14, v24
    move-object/from16 v15, v25
    move/from16 v9, v26
    move/from16 v8, v27
    move-object/from16 v7, v28
    goto :label_00f9
    :label_0150
    move/from16 v22, v0
    move-object/from16 v28, v7
    move/from16 v27, v8
    move/from16 v26, v9
    move-object/from16 v23, v10
    move-object v0, v11
    move-object/from16 v24, v14
    move-object/from16 v25, v15
    move-object v14, v12
    move/from16 v15, v18
    move/from16 v2, v20
    move/from16 v1, v22
    move v11, v1
    move/from16 v12, v27
    :label_0169
    if-ge v1, v13, :label_026c
    add-int/lit8 v10, v1, 0x1
    const/4 v1, 0x1
    iget v9, v0, Lb76/d;->r:F
    iget-object v8, v0, Lb76/d;->i:[F
    if-ge v10, v13, :label_0194
    aget v3, v8, v10
    cmpl-float v4, v3, v16
    if-eqz v4, :label_018a
    if-nez v2, :label_0194
    iget-boolean v2, v0, Lb76/d;->n:Z
    if-eqz v2, :label_0186
    cmpl-float v2, v3, v9
    if-nez v2, :label_0186
    move v2, v1
    goto :label_0188
    :label_0186
    move/from16 v2, v20
    :label_0188
    if-eqz v2, :label_0194
    :label_018a
    move v9, v12
    move/from16 v22, v13
    move-object/from16 v8, v23
    move-object/from16 v12, v28
    move v13, v10
    goto/16 :label_0262
    :label_0194
    move/from16 v18, v2
    move-object/from16 v7, v28
    iget-object v2, v7, Lb76/c;->v:Lb76/e;
    invoke-virtual {v2, v11, v10}, Lb76/e;->a(II)Ljava/lang/Object;
    move-result-object v2
    check-cast v2, Landroid/text/style/ImageSpan;
    sget-object v6, Lb76/d;->x:Landroid/text/TextPaint;
    if-eqz v2, :label_01d6
    invoke-virtual {v6, v14}, Landroid/text/TextPaint;->set(Landroid/text/TextPaint;)V
    const-string v3, ""
    const/16 v21, 0x0
    float-to-int v5, v12
    add-float v1, v17, v26
    float-to-int v4, v1
    move-object v1, v2
    move-object/from16 v2, v31
    move/from16 v22, v4
    move v4, v11
    move/from16 v27, v5
    move v5, v10
    move-object/from16 v28, v6
    move v6, v15
    move/from16 v29, v12
    move-object v12, v7
    move/from16 v7, v21
    move-object/from16 v21, v8
    move/from16 v8, v27
    move/from16 v27, v9
    move/from16 v9, v22
    move/from16 v22, v13
    move v13, v10
    move-object/from16 v10, v28
    invoke-virtual/range {v1 .. v10}, Landroid/text/style/ReplacementSpan;->draw(Landroid/graphics/Canvas;Ljava/lang/CharSequence;IIFIIILandroid/graphics/Paint;)V
    move-object/from16 v8, v23
    move/from16 v9, v29
    goto/16 :label_0255
    :label_01d6
    move-object/from16 v21, v8
    move/from16 v27, v9
    move/from16 v29, v12
    move/from16 v22, v13
    move-object v12, v7
    move v13, v10
    move-object v7, v6
    invoke-virtual {v7, v14}, Landroid/text/TextPaint;->set(Landroid/text/TextPaint;)V
    iget-object v2, v12, Lb76/c;->x:Lb76/e;
    invoke-virtual {v2, v11, v13}, Lb76/e;->a(II)Ljava/lang/Object;
    move-result-object v2
    check-cast v2, Landroid/text/style/AbsoluteSizeSpan;
    if-eqz v2, :label_01f3
    invoke-virtual {v2, v7}, Landroid/text/style/AbsoluteSizeSpan;->updateDrawState(Landroid/text/TextPaint;)V
    move v2, v1
    goto :label_01f5
    :label_01f3
    move/from16 v2, v20
    :label_01f5
    iget-object v3, v12, Lb76/c;->y:Lb76/e;
    invoke-virtual {v3, v11, v13}, Lb76/e;->a(II)Ljava/lang/Object;
    move-result-object v3
    check-cast v3, Landroid/text/style/RelativeSizeSpan;
    if-eqz v3, :label_0203
    invoke-virtual {v3, v7}, Landroid/text/style/RelativeSizeSpan;->updateDrawState(Landroid/text/TextPaint;)V
    move v2, v1
    :label_0203
    iget-object v3, v12, Lb76/c;->A:Lb76/e;
    invoke-virtual {v3, v11, v13}, Lb76/e;->a(II)Ljava/lang/Object;
    move-result-object v3
    check-cast v3, Landroid/text/style/ForegroundColorSpan;
    if-eqz v3, :label_0210
    invoke-virtual {v3, v7}, Landroid/text/style/ForegroundColorSpan;->updateDrawState(Landroid/text/TextPaint;)V
    :label_0210
    iget-object v3, v12, Lb76/c;->B:Lb76/e;
    invoke-virtual {v3, v11, v13}, Lb76/e;->a(II)Ljava/lang/Object;
    move-result-object v3
    check-cast v3, Landroid/text/style/ClickableSpan;
    if-eqz v3, :label_021d
    invoke-virtual {v3, v7}, Landroid/text/style/ClickableSpan;->updateDrawState(Landroid/text/TextPaint;)V
    :label_021d
    move-object/from16 v8, v23
    if-eqz v2, :label_022e
    iget v2, v8, Landroid/graphics/Paint$FontMetrics;->bottom:F
    sub-float v9, v26, v2
    iget v2, v8, Landroid/graphics/Paint$FontMetrics;->top:F
    add-float/2addr v9, v2
    div-float v9, v9, v19
    add-float v9, v17, v9
    sub-float/2addr v9, v2
    goto :label_0230
    :label_022e
    move/from16 v9, v29
    :label_0230
    float-to-int v2, v15
    sub-int v10, v13, v11
    add-int v3, v11, v10
    sub-int/2addr v3, v1
    if-ltz v3, :label_0249
    iget-object v1, v0, Lb76/d;->e:[C
    array-length v4, v1
    if-ge v3, v4, :label_0249
    aget-char v1, v1, v3
    const/16 v3, 0xa
    if-eq v1, v3, :label_0247
    const/16 v3, 0xd
    if-ne v1, v3, :label_0249
    :label_0247
    add-int/lit8 v10, v10, -0x1
    :label_0249
    move v4, v10
    iget-object v3, v0, Lb76/d;->e:[C
    int-to-float v5, v2
    move-object/from16 v1, v31
    move-object v2, v3
    move v3, v11
    move v6, v9
    invoke-virtual/range {v1 .. v7}, Landroid/graphics/Canvas;->drawText([CIIFFLandroid/graphics/Paint;)V
    :label_0255
    if-eqz v18, :label_0259
    add-float v15, v15, v27
    :label_0259
    aget v1, v21, v11
    iget v2, v0, Lb76/d;->m:F
    add-float/2addr v1, v2
    add-float/2addr v15, v1
    move v11, v13
    move/from16 v2, v20
    :label_0262
    move-object/from16 v23, v8
    move-object/from16 v28, v12
    move v1, v13
    move/from16 v13, v22
    move v12, v9
    goto/16 :label_0169
    :label_026c
    iget v0, v0, Lb76/d;->o:F
    add-float v17, v17, v0
    move-object/from16 v0, v30
    move-object/from16 v13, v31
    move-object/from16 v14, v24
    move-object/from16 v15, v25
    goto/16 :label_0095
    :label_027a
    invoke-virtual/range {v31 .. v31}, Landroid/graphics/Canvas;->restore()V
    :label_027d
    return-void
.end method

# file_id=6 method_idx=37275 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->onMeasure(II)V"
.method public onMeasure(II)V
    .registers 25

    move-object/from16 v0, v22
    iget-boolean v1, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->e:Z
    if-eqz v1, :label_0026
    invoke-virtual/range {v22 .. v22}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v1
    move/from16 v2, v23
    move/from16 v3, v24
    invoke-virtual {v1, v2, v3}, Landroid/view/View;->measure(II)V
    invoke-virtual/range {v22 .. v22}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v1
    invoke-virtual {v1}, Landroid/view/View;->getMeasuredWidth()I
    move-result v1
    invoke-virtual/range {v22 .. v22}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v2
    invoke-virtual {v2}, Landroid/view/View;->getMeasuredHeight()I
    move-result v2
    invoke-virtual {v0, v1, v2}, Landroid/view/View;->setMeasuredDimension(II)V
    goto/16 :label_01f9
    :label_0026
    move/from16 v2, v23
    move/from16 v3, v24
    invoke-static/range {v23 .. v23}, Landroid/view/View$MeasureSpec;->getMode(I)I
    move-result v1
    invoke-static/range {v24 .. v24}, Landroid/view/View$MeasureSpec;->getMode(I)I
    move-result v4
    invoke-static/range {v23 .. v23}, Landroid/view/View$MeasureSpec;->getSize(I)I
    move-result v2
    invoke-static/range {v24 .. v24}, Landroid/view/View$MeasureSpec;->getSize(I)I
    move-result v3
    if-gtz v2, :label_0048
    if-nez v4, :label_0048
    invoke-virtual/range {v22 .. v22}, Landroid/view/View;->getResources()Landroid/content/res/Resources;
    move-result-object v2
    invoke-virtual {v2}, Landroid/content/res/Resources;->getDisplayMetrics()Landroid/util/DisplayMetrics;
    move-result-object v2
    iget v2, v2, Landroid/util/DisplayMetrics;->widthPixels:I
    :label_0048
    if-gtz v3, :label_004f
    if-nez v4, :label_004f
    const v3, 0x7fffffff
    :label_004f
    iget v5, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->r:I
    if-lez v5, :label_0056
    if-ge v5, v2, :label_0056
    move v2, v5
    :label_0056
    iget v5, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->s:I
    if-lez v5, :label_005d
    if-ge v5, v3, :label_005d
    move v3, v5
    :label_005d
    invoke-virtual/range {v22 .. v22}, Landroid/view/View;->getPaddingLeft()I
    move-result v5
    sub-int v5, v2, v5
    invoke-virtual/range {v22 .. v22}, Landroid/view/View;->getPaddingRight()I
    move-result v6
    sub-int/2addr v5, v6
    invoke-virtual/range {v22 .. v22}, Landroid/view/View;->getPaddingTop()I
    move-result v6
    sub-int v6, v3, v6
    invoke-virtual/range {v22 .. v22}, Landroid/view/View;->getPaddingBottom()I
    move-result v7
    sub-int/2addr v6, v7
    int-to-float v10, v5
    int-to-float v11, v6
    iget-object v5, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->x:Ljava/lang/CharSequence;
    invoke-static {v5}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v5
    if-eqz v5, :label_0080
    iget-object v5, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->z:Ljava/lang/CharSequence;
    goto :label_0082
    :label_0080
    iget-object v5, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->x:Ljava/lang/CharSequence;
    :label_0082
    invoke-static {v5}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v6
    const/16 v19, 0x0
    const/16 v20, 0x1
    if-nez v6, :label_00c1
    sget-object v6, Lcom/tencent/neattextview/textview/view/NeatTextView;->K:Landroid/util/LruCache;
    invoke-interface {v5}, Ljava/lang/CharSequence;->toString()Ljava/lang/String;
    move-result-object v8
    invoke-virtual {v0, v8}, Lcom/tencent/neattextview/textview/view/NeatTextView;->f(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v8
    invoke-virtual {v6, v8}, Landroid/util/LruCache;->get(Ljava/lang/Object;)Ljava/lang/Object;
    move-result-object v6
    check-cast v6, Lcom/tencent/neattextview/textview/view/h;
    if-eqz v6, :label_00a1
    iget-object v6, v6, Lcom/tencent/neattextview/textview/view/h;->b:[F
    goto :label_00c4
    :label_00a1
    iget-object v6, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->H:Lcom/tencent/neattextview/textview/view/g;
    if-eqz v6, :label_00bd
    iget-object v8, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->h:Landroid/text/TextPaint;
    invoke-virtual {v8}, Landroid/graphics/Paint;->getTextSize()F
    move-result v8
    iget-object v9, v6, Lcom/tencent/neattextview/textview/view/g;->d:Landroid/text/TextPaint;
    invoke-virtual {v9}, Landroid/graphics/Paint;->getTextSize()F
    move-result v9
    cmpl-float v8, v8, v9
    if-eqz v8, :label_00b6
    goto :label_00bd
    :label_00b6
    iget-boolean v8, v6, Lcom/tencent/neattextview/textview/view/g;->g:Z
    if-eqz v8, :label_00bd
    iget-object v6, v6, Lcom/tencent/neattextview/textview/view/g;->f:[F
    goto :label_00be
    :label_00bd
    const/4 v6, 0x0
    :label_00be
    move/from16 v21, v20
    goto :label_00c6
    :label_00c1
    const-string v5, ""
    const/4 v6, 0x0
    :label_00c4
    move/from16 v21, v19
    :label_00c6
    new-instance v15, Lcom/tencent/neattextview/textview/layout/NeatLayout;
    invoke-direct {v15, v5, v6}, Lcom/tencent/neattextview/textview/layout/NeatLayout;-><init>(Ljava/lang/CharSequence;[F)V
    iput-object v15, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    iget-object v5, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->I:[F
    if-nez v5, :label_0104
    invoke-virtual/range {v22 .. v22}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getPaint()Landroid/text/TextPaint;
    move-result-object v8
    invoke-virtual/range {v22 .. v22}, Landroid/view/View;->getPaddingLeft()I
    move-result v5
    int-to-float v5, v5
    invoke-virtual/range {v22 .. v22}, Landroid/view/View;->getPaddingTop()I
    move-result v6
    int-to-float v12, v6
    invoke-virtual/range {v22 .. v22}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getLineHeight()I
    move-result v6
    int-to-float v13, v6
    iget v14, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->q:I
    iget-object v6, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->E:Landroid/text/TextUtils$TruncateAt;
    iget v9, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->F:F
    iget-boolean v7, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->G:Z
    move/from16 v23, v2
    iget v2, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->D:I
    move/from16 v17, v7
    move-object v7, v15
    move/from16 v16, v9
    move v9, v10
    move v10, v11
    move v11, v5
    move-object v15, v6
    move/from16 v18, v2
    invoke-virtual/range {v7 .. v18}, Lb76/c;->r(Landroid/text/TextPaint;FFFFFILandroid/text/TextUtils$TruncateAt;FZI)V
    move/from16 v16, v3
    move/from16 v17, v4
    goto/16 :label_0182
    :label_0104
    move/from16 v23, v2
    invoke-virtual/range {v22 .. v22}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getPaint()Landroid/text/TextPaint;
    move-result-object v2
    iget-object v5, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->I:[F
    invoke-virtual/range {v22 .. v22}, Landroid/view/View;->getPaddingLeft()I
    move-result v6
    int-to-float v6, v6
    invoke-virtual/range {v22 .. v22}, Landroid/view/View;->getPaddingTop()I
    move-result v8
    int-to-float v8, v8
    invoke-virtual/range {v22 .. v22}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getLineHeight()I
    move-result v9
    int-to-float v12, v9
    iget v13, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->q:I
    iget-object v14, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->E:Landroid/text/TextUtils$TruncateAt;
    iget v9, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->F:F
    iget-boolean v7, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->G:Z
    move/from16 v16, v3
    iget v3, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->D:I
    move/from16 v17, v7
    new-instance v7, Landroid/text/TextPaint;
    invoke-direct {v7, v2}, Landroid/text/TextPaint;-><init>(Landroid/graphics/Paint;)V
    iput-object v7, v15, Lb76/c;->d:Landroid/text/TextPaint;
    iput v9, v15, Lb76/c;->p:F
    iput v10, v15, Lb76/c;->l:F
    iput v6, v15, Lb76/c;->m:F
    iput v8, v15, Lb76/c;->n:F
    iput v13, v15, Lb76/c;->r:I
    iput-object v14, v15, Lb76/c;->q:Landroid/text/TextUtils$TruncateAt;
    iput v12, v15, Lb76/c;->o:F
    const/4 v6, 0x0
    iput-object v6, v15, Lb76/c;->u:[F
    iput v3, v15, Lb76/c;->s:I
    iget-object v3, v15, Lb76/c;->a:Ljava/lang/CharSequence;
    invoke-interface {v3}, Ljava/lang/CharSequence;->length()I
    move-result v6
    iget-object v7, v15, Lb76/c;->e:[F
    if-nez v7, :label_0156
    new-array v7, v6, [F
    iput-object v7, v15, Lb76/c;->e:[F
    iget-object v8, v15, Lb76/c;->b:Ljava/lang/String;
    invoke-virtual {v2, v8, v7}, Landroid/graphics/Paint;->getTextWidths(Ljava/lang/String;[F)I
    :label_0156
    new-array v6, v6, [Z
    iput-object v6, v15, Lb76/c;->F:[Z
    invoke-virtual {v15, v3, v2, v6}, Lb76/c;->t(Ljava/lang/CharSequence;Landroid/text/TextPaint;[Z)V
    invoke-virtual {v15, v2}, Lb76/c;->u(Landroid/graphics/Paint;)V
    array-length v3, v5
    new-array v3, v3, [F
    move/from16 v6, v19
    :label_0165
    array-length v7, v5
    if-ge v6, v7, :label_0171
    aget v7, v5, v6
    sub-float v7, v10, v7
    aput v7, v3, v6
    add-int/lit8 v6, v6, 0x1
    goto :label_0165
    :label_0171
    move/from16 v6, v17
    move-object v7, v15
    move-object v8, v2
    move v5, v9
    move-object v9, v3
    move-object v3, v14
    move/from16 v17, v4
    move-object v4, v15
    move v15, v6
    invoke-virtual/range {v7 .. v15}, Lcom/tencent/neattextview/textview/layout/NeatLayout;->p(Landroid/text/TextPaint;[FFFFILandroid/text/TextUtils$TruncateAt;Z)V
    invoke-virtual {v4, v3, v5, v2}, Lb76/c;->q(Landroid/text/TextUtils$TruncateAt;FLandroid/text/TextPaint;)V
    :label_0182
    if-eqz v21, :label_019c
    sget-object v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->K:Landroid/util/LruCache;
    iget-object v3, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    iget-object v3, v3, Lb76/c;->b:Ljava/lang/String;
    invoke-virtual {v0, v3}, Lcom/tencent/neattextview/textview/view/NeatTextView;->f(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v3
    new-instance v4, Lcom/tencent/neattextview/textview/view/h;
    iget-boolean v5, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->e:Z
    iget-object v6, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    iget-object v6, v6, Lb76/c;->e:[F
    invoke-direct {v4, v5, v6}, Lcom/tencent/neattextview/textview/view/h;-><init>(Z[F)V
    invoke-virtual {v2, v3, v4}, Landroid/util/LruCache;->put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
    :label_019c
    iget-object v2, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->g:Lcom/tencent/neattextview/textview/view/e;
    iget-object v3, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    invoke-virtual {v2}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    new-instance v4, Ljava/lang/ref/WeakReference;
    invoke-direct {v4, v3}, Ljava/lang/ref/WeakReference;-><init>(Ljava/lang/Object;)V
    iput-object v4, v2, Lcom/tencent/neattextview/textview/view/e;->d:Ljava/lang/ref/WeakReference;
    iget-object v2, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    invoke-virtual {v2}, Lb76/c;->s()[F
    move-result-object v2
    const/high16 v3, 0x40000000
    if-ne v1, v3, :label_01b7
    move/from16 v1, v23
    goto :label_01cd
    :label_01b7
    aget v1, v2, v19
    invoke-virtual/range {v22 .. v22}, Landroid/view/View;->getPaddingLeft()I
    move-result v4
    int-to-float v4, v4
    add-float/2addr v1, v4
    invoke-virtual/range {v22 .. v22}, Landroid/view/View;->getPaddingRight()I
    move-result v4
    int-to-float v4, v4
    add-float/2addr v1, v4
    iget v4, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->r:I
    int-to-float v4, v4
    invoke-static {v1, v4}, Ljava/lang/Math;->min(FF)F
    move-result v1
    float-to-int v1, v1
    :label_01cd
    move/from16 v4, v17
    if-ne v4, v3, :label_01d4
    move/from16 v3, v16
    goto :label_01ea
    :label_01d4
    aget v2, v2, v20
    invoke-virtual/range {v22 .. v22}, Landroid/view/View;->getPaddingTop()I
    move-result v3
    int-to-float v3, v3
    add-float/2addr v2, v3
    invoke-virtual/range {v22 .. v22}, Landroid/view/View;->getPaddingBottom()I
    move-result v3
    int-to-float v3, v3
    add-float/2addr v2, v3
    iget v3, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->s:I
    int-to-float v3, v3
    invoke-static {v2, v3}, Ljava/lang/Math;->min(FF)F
    move-result v2
    float-to-int v3, v2
    :label_01ea
    iget v2, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->t:I
    invoke-static {v1, v2}, Ljava/lang/Math;->max(II)I
    move-result v1
    iget v2, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->u:I
    invoke-static {v3, v2}, Ljava/lang/Math;->max(II)I
    move-result v2
    invoke-virtual {v0, v1, v2}, Landroid/view/View;->setMeasuredDimension(II)V
    :label_01f9
    return-void
.end method

# file_id=6 method_idx=37276 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->onTouchEvent(Landroid/view/MotionEvent;)Z"
.method public onTouchEvent(Landroid/view/MotionEvent;)Z
    .registers 3

    iget-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->A:Lcom/tencent/neattextview/textview/view/i;
    if-eqz v0, :label_000c
    invoke-virtual {v0, v1, v2}, Lcom/tencent/neattextview/textview/view/i;->onTouch(Landroid/view/View;Landroid/view/MotionEvent;)Z
    move-result v0
    if-eqz v0, :label_000c
    const/4 v2, 0x1
    return v2
    :label_000c
    invoke-super {v1, v2}, Landroid/view/View;->onTouchEvent(Landroid/view/MotionEvent;)Z
    move-result v2
    return v2
.end method

# file_id=6 method_idx=37277 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->postInvalidate()V"
.method public postInvalidate()V
    .registers 1

    invoke-super {v0}, Landroid/view/View;->postInvalidate()V
    return-void
.end method

# file_id=6 method_idx=37278 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setEllipsize(Landroid/text/TextUtils$TruncateAt;)V"
.method public setEllipsize(Landroid/text/TextUtils$TruncateAt;)V
    .registers 3

    iget-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->E:Landroid/text/TextUtils$TruncateAt;
    if-eq v0, v2, :label_001c
    iput-object v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->E:Landroid/text/TextUtils$TruncateAt;
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v2
    iget-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->E:Landroid/text/TextUtils$TruncateAt;
    invoke-virtual {v2, v0}, Landroid/widget/TextView;->setEllipsize(Landroid/text/TextUtils$TruncateAt;)V
    iget-object v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    if-eqz v2, :label_001c
    const/4 v2, 0x0
    iput-object v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    invoke-virtual {v1}, Landroid/view/View;->requestLayout()V
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    :label_001c
    return-void
.end method

# file_id=6 method_idx=37279 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setHeight(I)V"
.method public setHeight(I)V
    .registers 3

    iput v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->s:I
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    invoke-virtual {v0, v2}, Landroid/widget/TextView;->setMaxHeight(I)V
    invoke-virtual {v1}, Landroid/view/View;->requestLayout()V
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    return-void
.end method

# file_id=6 method_idx=37280 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setHint(I)V"
.method public final setHint(I)V
    .registers 3

    invoke-virtual {v1}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v0
    invoke-virtual {v0}, Landroid/content/Context;->getResources()Landroid/content/res/Resources;
    move-result-object v0
    invoke-virtual {v0, v2}, Landroid/content/res/Resources;->getText(I)Ljava/lang/CharSequence;
    move-result-object v2
    invoke-virtual {v1, v2}, Lcom/tencent/neattextview/textview/view/NeatTextView;->setHint(Ljava/lang/CharSequence;)V
    return-void
.end method

# file_id=6 method_idx=37281 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setHint(Ljava/lang/CharSequence;)V"
.method public final setHint(Ljava/lang/CharSequence;)V
    .registers 3

    invoke-static {v2}, Landroid/text/TextUtils;->stringOrSpannedString(Ljava/lang/CharSequence;)Ljava/lang/CharSequence;
    move-result-object v2
    iput-object v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->z:Ljava/lang/CharSequence;
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v2
    iget-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->z:Ljava/lang/CharSequence;
    invoke-virtual {v2, v0}, Landroid/widget/TextView;->setHint(Ljava/lang/CharSequence;)V
    iget-object v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->x:Ljava/lang/CharSequence;
    invoke-static {v2}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v2
    if-eqz v2, :label_001a
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->e()V
    :label_001a
    return-void
.end method

# file_id=6 method_idx=37282 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setHintTextColor(I)V"
.method public final setHintTextColor(I)V
    .registers 3

    invoke-static {v2}, Landroid/content/res/ColorStateList;->valueOf(I)Landroid/content/res/ColorStateList;
    move-result-object v0
    iput-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->m:Landroid/content/res/ColorStateList;
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    invoke-virtual {v0, v2}, Landroid/widget/TextView;->setHintTextColor(I)V
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->m()V
    return-void
.end method

# file_id=6 method_idx=37283 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setLineEndExtraWidths([F)V"
.method public setLineEndExtraWidths([F)V
    .registers 2

    iput-object v1, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->I:[F
    return-void
.end method

# file_id=6 method_idx=37284 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setLines(I)V"
.method public setLines(I)V
    .registers 3

    iput v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->q:I
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    invoke-virtual {v0, v2}, Landroid/widget/TextView;->setLines(I)V
    invoke-virtual {v1}, Landroid/view/View;->requestLayout()V
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    return-void
.end method

# file_id=6 method_idx=37285 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setLinkTextColor(I)V"
.method public final setLinkTextColor(I)V
    .registers 2

    invoke-static {v1}, Landroid/content/res/ColorStateList;->valueOf(I)Landroid/content/res/ColorStateList;
    move-result-object v1
    iput-object v1, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->n:Landroid/content/res/ColorStateList;
    invoke-virtual {v0}, Lcom/tencent/neattextview/textview/view/NeatTextView;->m()V
    return-void
.end method

# file_id=6 method_idx=37286 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setMaxHeight(I)V"
.method public setMaxHeight(I)V
    .registers 3

    iput v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->s:I
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    invoke-virtual {v0, v2}, Landroid/widget/TextView;->setMaxHeight(I)V
    invoke-virtual {v1}, Landroid/view/View;->requestLayout()V
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    return-void
.end method

# file_id=6 method_idx=37287 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setMaxLines(I)V"
.method public setMaxLines(I)V
    .registers 3

    iput v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->q:I
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    invoke-virtual {v0, v2}, Landroid/widget/TextView;->setMaxLines(I)V
    invoke-virtual {v1}, Landroid/view/View;->requestLayout()V
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    return-void
.end method

# file_id=6 method_idx=37288 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setMaxWidth(I)V"
.method public setMaxWidth(I)V
    .registers 3

    iput v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->r:I
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    invoke-virtual {v0, v2}, Landroid/widget/TextView;->setMaxWidth(I)V
    invoke-virtual {v1}, Landroid/view/View;->requestLayout()V
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    return-void
.end method

# file_id=6 method_idx=37289 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setMinHeight(I)V"
.method public setMinHeight(I)V
    .registers 3

    iput v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->u:I
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    invoke-virtual {v0, v2}, Landroid/widget/TextView;->setMinHeight(I)V
    invoke-virtual {v1}, Landroid/view/View;->requestLayout()V
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    return-void
.end method

# file_id=6 method_idx=37290 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setMinWidth(I)V"
.method public setMinWidth(I)V
    .registers 3

    iput v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->t:I
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    invoke-virtual {v0, v2}, Landroid/widget/TextView;->setMinWidth(I)V
    invoke-virtual {v1}, Landroid/view/View;->requestLayout()V
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    return-void
.end method

# file_id=6 method_idx=37291 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setNeatEnable(Z)V"
.method public setNeatEnable(Z)V
    .registers 2

    iput-boolean v1, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->B:Z
    return-void
.end method

# file_id=6 method_idx=37292 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setOnDoubleClickListener(Lcom/tencent/neattextview/textview/view/f;)V"
.method public setOnDoubleClickListener(Lcom/tencent/neattextview/textview/view/f;)V
    .registers 2

    iput-object v1, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->C:Lcom/tencent/neattextview/textview/view/f;
    return-void
.end method

# file_id=6 method_idx=37293 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setPadding(IIII)V"
.method public setPadding(IIII)V
    .registers 6

    invoke-virtual {v1}, Landroid/view/View;->getPaddingLeft()I
    move-result v0
    if-ne v2, v0, :label_0018
    invoke-virtual {v1}, Landroid/view/View;->getPaddingRight()I
    move-result v0
    if-ne v4, v0, :label_0018
    invoke-virtual {v1}, Landroid/view/View;->getPaddingTop()I
    move-result v0
    if-ne v3, v0, :label_0018
    invoke-virtual {v1}, Landroid/view/View;->getPaddingBottom()I
    move-result v0
    if-eq v5, v0, :label_001b
    :label_0018
    const/4 v0, 0x0
    iput-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    :label_001b
    invoke-super {v1, v2, v3, v4, v5}, Landroid/view/View;->setPadding(IIII)V
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    invoke-virtual {v0, v2, v3, v4, v5}, Landroid/widget/TextView;->setPadding(IIII)V
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    return-void
.end method

# file_id=6 method_idx=37294 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setRawTextSize(F)V"
.method private setRawTextSize(F)V
    .registers 3

    iget-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->h:Landroid/text/TextPaint;
    invoke-virtual {v0}, Landroid/graphics/Paint;->getTextSize()F
    move-result v0
    cmpl-float v0, v2, v0
    if-eqz v0, :label_001c
    iget-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->h:Landroid/text/TextPaint;
    invoke-virtual {v0, v2}, Landroid/graphics/Paint;->setTextSize(F)V
    iget-object v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->d:Lb76/c;
    if-eqz v2, :label_001c
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->e()V
    invoke-virtual {v1}, Landroid/view/View;->requestLayout()V
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    :label_001c
    return-void
.end method

# file_id=6 method_idx=37295 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setSmartLetterEnable(Z)V"
.method public setSmartLetterEnable(Z)V
    .registers 2

    iput-boolean v1, v0, Lcom/tencent/neattextview/textview/view/NeatTextView;->G:Z
    return-void
.end method

# file_id=6 method_idx=37296 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setSpacingAdd(I)V"
.method public setSpacingAdd(I)V
    .registers 4

    int-to-float v3, v3
    iput v3, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->v:F
    invoke-virtual {v2}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    iget v1, v2, Lcom/tencent/neattextview/textview/view/NeatTextView;->w:F
    invoke-virtual {v0, v3, v1}, Landroid/widget/TextView;->setLineSpacing(FF)V
    invoke-virtual {v2}, Landroid/view/View;->requestLayout()V
    invoke-virtual {v2}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    return-void
.end method

# file_id=6 method_idx=37297 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setTextColor(I)V"
.method public setTextColor(I)V
    .registers 3

    invoke-static {v2}, Landroid/content/res/ColorStateList;->valueOf(I)Landroid/content/res/ColorStateList;
    move-result-object v0
    iput-object v0, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->i:Landroid/content/res/ColorStateList;
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    invoke-virtual {v0, v2}, Landroid/widget/TextView;->setTextColor(I)V
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->m()V
    return-void
.end method

# file_id=6 method_idx=37298 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setTextGravity(I)V"
.method public setTextGravity(I)V
    .registers 3

    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    invoke-virtual {v0, v2}, Landroid/widget/TextView;->setGravity(I)V
    const v0, 0x800007
    and-int/2addr v0, v2
    if-nez v0, :label_0011
    const v0, 0x800003
    or-int/2addr v2, v0
    :label_0011
    and-int/lit8 v0, v2, 0x70
    if-nez v0, :label_0017
    or-int/lit8 v2, v2, 0x30
    :label_0017
    iput v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->D:I
    return-void
.end method

# file_id=6 method_idx=37299 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setTextSize(F)V"
.method public setTextSize(F)V
    .registers 3

    const/4 v0, 0x2
    invoke-virtual {v1, v0, v2}, Lcom/tencent/neattextview/textview/view/NeatTextView;->l(IF)V
    return-void
.end method

# file_id=6 method_idx=37300 source="/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk" entry="classes15.dex" descriptor="Lcom/tencent/neattextview/textview/view/NeatTextView;->setWidth(I)V"
.method public setWidth(I)V
    .registers 3

    iput v2, v1, Lcom/tencent/neattextview/textview/view/NeatTextView;->r:I
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;
    move-result-object v0
    invoke-virtual {v0, v2}, Landroid/widget/TextView;->setMaxWidth(I)V
    invoke-virtual {v1}, Landroid/view/View;->requestLayout()V
    invoke-virtual {v1}, Lcom/tencent/neattextview/textview/view/NeatTextView;->invalidate()V
    return-void
.end method

