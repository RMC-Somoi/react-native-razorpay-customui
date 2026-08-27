#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

NSDictionary<NSString *, id> *RZPFilterPublicNativeData(id _Nullable data);
NSString *_Nullable RZPFirstNonEmptyString(id _Nullable data,
                                           NSArray<NSString *> *aliases);
NSArray<NSString *> *RZPPaymentOrderIDAliases(void);
NSArray<NSString *> *RZPPaymentSignatureAliases(void);

NS_ASSUME_NONNULL_END
