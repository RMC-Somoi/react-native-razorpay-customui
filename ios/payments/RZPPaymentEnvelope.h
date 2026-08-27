#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

NSString *_Nullable RZPPaymentSerializeSuccessEnvelope(id _Nullable paymentID,
                                                       id _Nullable data);
BOOL RZPPaymentCallbackIndicatesCancellation(int32_t code,
                                             id _Nullable description);

NS_ASSUME_NONNULL_END
